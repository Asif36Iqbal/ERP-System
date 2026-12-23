package com.erp.billing;

import com.erp.admin.AuditService;
import com.erp.common.*;
import com.erp.finance.*;
import com.erp.partner.*;
import com.erp.security.CurrentUser;
import com.erp.trade.*;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import static com.erp.common.BusinessException.check;

/** Customer invoices, supplier bills and their payments. Both kinds share one flow with debit and credit swapped. */
@Service
@RequiredArgsConstructor
@Transactional
public class InvoiceService {
    private final InvoiceRepository invoices;
    private final PaymentRepository payments;
    private final AccountRepository accounts;
    private final Ledger ledger;
    private final Sequences sequences;
    private final AuditService audit;
    private final Db db;

    public record LineInput(@NotNull Long accountId, @NotBlank @Size(max = 255) String description,
                            @NotNull @Positive @Digits(integer = 13, fraction = 3) BigDecimal quantity,
                            @NotNull @PositiveOrZero @Digits(integer = 13, fraction = 4) BigDecimal unitPrice,
                            @DecimalMin("0") @DecimalMax("100") @Digits(integer = 3, fraction = 2) BigDecimal taxRate) {
    }

    public record InvoiceInput(@NotNull InvoiceKind kind, @NotNull Long partnerId, @NotNull LocalDate invoiceDate,
                               LocalDate dueDate, @Size(max = 60) String externalReference, @Size(max = 1000) String notes,
                               @NotEmpty @Size(max = 200) List<@Valid LineInput> lines) {
    }

    public record PaymentInput(@NotNull Long invoiceId, @NotNull Long accountId, @NotNull LocalDate paymentDate,
                               @NotNull @Positive @Digits(integer = 15, fraction = 2) BigDecimal amount,
                               @NotNull PaymentMethod method, @Size(max = 120) String reference) {
    }

    public record InvoiceRow(Long id, String number, InvoiceKind kind, String partnerName, String externalReference,
                             LocalDate invoiceDate, LocalDate dueDate, InvoiceStatus status, boolean overdue,
                             BigDecimal total, BigDecimal balance) {
        static InvoiceRow of(Invoice i) {
            return new InvoiceRow(i.getId(), i.getNumber(), i.getKind(), i.partner().getName(), i.getExternalReference(),
                    i.getInvoiceDate(), i.getDueDate(), i.getStatus(), isOverdue(i), i.getTotal(), i.balance());
        }
    }

    public record LineView(String description, String accountName, BigDecimal quantity, BigDecimal unitPrice,
                           BigDecimal discountPct, BigDecimal taxRate, BigDecimal net, BigDecimal tax) {
    }

    public record PaymentView(Long id, String number, Long invoiceId, String invoiceNumber, InvoiceKind kind,
                              String partnerName, LocalDate paymentDate, BigDecimal amount, PaymentMethod method,
                              String accountName, String reference, boolean voided) {
        static PaymentView of(Payment p) {
            Invoice i = p.getInvoice();
            return new PaymentView(p.getId(), p.getNumber(), i.getId(), i.getNumber(), i.getKind(), i.partner().getName(),
                    p.getPaymentDate(), p.getAmount(), p.getMethod(), p.getAccount().getName(), p.getReference(), p.isVoided());
        }
    }

    public record InvoiceView(Long id, String number, InvoiceKind kind, Long partnerId, String partnerName,
                              String partnerAddress, String partnerTaxNumber, Long orderId, String orderNumber,
                              String externalReference, LocalDate invoiceDate, LocalDate dueDate, InvoiceStatus status,
                              boolean overdue, BigDecimal subtotal, BigDecimal tax, BigDecimal total, BigDecimal amountPaid,
                              BigDecimal balance, String notes, List<LineView> lines, List<PaymentView> payments) {
    }

    private static boolean isOverdue(Invoice i) {
        return i.balance().signum() > 0 && i.getDueDate().isBefore(LocalDate.now());
    }

    @Transactional(readOnly = true)
    public PageResult<InvoiceRow> search(InvoiceKind kind, PageQuery query, InvoiceStatus status, boolean overdue, Long partnerId) {
        return PageResult.of(invoices.search(kind, query.like(), status, overdue, partnerId, query.newestFirst()), InvoiceRow::of);
    }

    @Transactional(readOnly = true)
    public InvoiceView get(Long id) {
        return view(db.get(Invoice.class, id));
    }

    @Transactional(readOnly = true)
    public PageResult<PaymentView> searchPayments(PageQuery query, InvoiceKind kind) {
        return PageResult.of(payments.search(query.like(), kind, query.newestFirst()), PaymentView::of);
    }

    /** An invoice without an order, for example rent or consulting. */
    public InvoiceView createManual(InvoiceInput in) {
        Invoice i = newInvoice(in.kind(), in.kind() == InvoiceKind.CUSTOMER
                ? db.get(Customer.class, in.partnerId()) : db.get(Supplier.class, in.partnerId()), in.invoiceDate());
        check(i.partner().isActive(), i.partner().getName() + " is not active");
        if (in.dueDate() != null) i.setDueDate(in.dueDate());
        check(!i.getDueDate().isBefore(i.getInvoiceDate()), "The due date cannot be before the invoice date");
        i.setExternalReference(in.externalReference());
        i.setNotes(in.notes());
        for (LineInput l : in.lines()) {
            Account a = db.get(Account.class, l.accountId());
            boolean allowed = in.kind() == InvoiceKind.CUSTOMER ? a.getType() == AccountType.INCOME
                    : a.getType() == AccountType.EXPENSE || a.getType() == AccountType.ASSET;
            check(allowed && a.isActive() && !a.isControl() && !a.isCash(), a.getName() + " cannot be used on this kind of invoice");
            addLine(i, a, null, l.description(), l.quantity(), l.unitPrice(), BigDecimal.ZERO, Money.orZero(l.taxRate()),
                    Money.net(l.quantity(), l.unitPrice(), BigDecimal.ZERO));
        }
        finish(i);
        audit.log("CREATE", "Invoice", i.getNumber());
        return view(i);
    }

    /** Invoices all quantities that were delivered and not invoiced. The caller holds the lock on the order. */
    public Invoice fromOrder(TradeOrder<?> order, LocalDate date, String reference) {
        boolean sale = order instanceof SalesOrder;
        Invoice i = newInvoice(sale ? InvoiceKind.CUSTOMER : InvoiceKind.SUPPLIER, order.getPartner(), date);
        if (order instanceof SalesOrder so) i.setSalesOrder(so);
        if (order instanceof PurchaseOrder po) i.setPurchaseOrder(po);
        i.setExternalReference(reference);
        Account account = accounts.findBySystemKey(sale ? AccountKey.SALES : AccountKey.GOODS_RECEIVED_NOT_INVOICED);
        for (OrderLine l : order.getLines()) {
            BigDecimal quantity = l.uninvoicedQty();
            if (quantity.signum() == 0) continue;
            // What is delivered minus what is invoiced, so that partial invoices add up to the line total exactly.
            BigDecimal net = l.net(l.getFulfilledQty()).subtract(l.getInvoicedNet());
            addLine(i, account, l.getId(), l.getDescription(), quantity, l.getUnitPrice(), l.getDiscountPct(), l.getTaxRate(), net);
            l.setInvoicedQty(l.getInvoicedQty().add(quantity));
            l.setInvoicedNet(l.getInvoicedNet().add(net));
        }
        finish(i);
        return i;
    }

    private Invoice newInvoice(InvoiceKind kind, Partner partner, LocalDate date) {
        Invoice i = new Invoice();
        i.setKind(kind);
        if (partner instanceof Customer c) i.setCustomer(c);
        if (partner instanceof Supplier s) i.setSupplier(s);
        i.setNumber(sequences.next(kind == InvoiceKind.CUSTOMER ? "INV" : "BILL"));
        i.setInvoiceDate(date);
        i.setDueDate(date.plusDays(partner.getPaymentTermsDays()));
        return i;
    }

    private void addLine(Invoice i, Account account, Long orderLineId, String description, BigDecimal quantity,
                         BigDecimal unitPrice, BigDecimal discount, BigDecimal taxRate, BigDecimal net) {
        InvoiceLine l = new InvoiceLine();
        l.setInvoice(i);
        l.setPosition(i.getLines().size());
        l.setAccount(account);
        l.setOrderLineId(orderLineId);
        l.setDescription(description);
        l.setQuantity(quantity);
        l.setUnitPrice(unitPrice);
        l.setDiscountPct(discount);
        l.setTaxRate(taxRate);
        l.setNet(net);
        l.setTax(Money.percent(net, taxRate));
        i.getLines().add(l);
        i.setSubtotal(i.getSubtotal().add(net));
        i.setTax(i.getTax().add(l.getTax()));
        i.setTotal(i.getSubtotal().add(i.getTax()));
    }

    private void finish(Invoice i) {
        ledger.checkOpen(i.getInvoiceDate());
        i.updateStatus();
        invoices.saveAndFlush(i);
        boolean sale = i.getKind() == InvoiceKind.CUSTOMER;
        var draft = new Ledger.Draft(i.getInvoiceDate(), (sale ? "Invoice " : "Bill ") + i.getNumber() + " " + i.partner().getName())
                .source("INVOICE", i.getId(), i.getNumber());
        if (sale) draft.debit(AccountKey.ACCOUNTS_RECEIVABLE, i.getTotal());
        // One posting per account keeps the journal readable.
        Map<Account, BigDecimal> byAccount = i.getLines().stream().collect(Collectors.groupingBy(InvoiceLine::getAccount,
                java.util.LinkedHashMap::new, Collectors.reducing(BigDecimal.ZERO, InvoiceLine::getNet, BigDecimal::add)));
        byAccount.forEach((account, net) -> {
            if (sale) draft.credit(account, net);
            else draft.debit(account, net);
        });
        if (sale) draft.credit(AccountKey.OUTPUT_TAX, i.getTax());
        else draft.debit(AccountKey.INPUT_TAX, i.getTax()).credit(AccountKey.ACCOUNTS_PAYABLE, i.getTotal());
        ledger.post(draft);
    }

    /** Cancels an invoice by reversing its postings; order lines can then be invoiced again. */
    public InvoiceView voidInvoice(Long id) {
        Invoice i = db.get(Invoice.class, id);
        // Same lock order as invoicing: first the order, then the invoice.
        if (i.getSalesOrder() != null) db.lock(SalesOrder.class, i.getSalesOrder().getId());
        if (i.getPurchaseOrder() != null) db.lock(PurchaseOrder.class, i.getPurchaseOrder().getId());
        i = db.lock(Invoice.class, id);
        check(i.getStatus() != InvoiceStatus.VOID, i.getNumber() + " is already void");
        check(i.getAmountPaid().signum() == 0, "Void the payments of " + i.getNumber() + " first");
        if (i.order() != null) {
            Map<Long, OrderLine> lines = i.order().getLines().stream().collect(Collectors.toMap(OrderLine::getId, Function.identity()));
            for (InvoiceLine l : i.getLines()) {
                OrderLine ol = lines.get(l.getOrderLineId());
                ol.setInvoicedQty(ol.getInvoicedQty().subtract(l.getQuantity()));
                ol.setInvoicedNet(ol.getInvoicedNet().subtract(l.getNet()));
            }
        }
        ledger.reverseSource("INVOICE", i.getId(), LocalDate.now());
        i.setStatus(InvoiceStatus.VOID);
        audit.log("VOID", "Invoice", i.getNumber());
        return view(i);
    }

    public PaymentView pay(PaymentInput in) {
        Invoice i = db.lock(Invoice.class, in.invoiceId());
        check(i.getStatus() != InvoiceStatus.VOID, i.getNumber() + " is void");
        check(in.amount().compareTo(i.balance()) <= 0, "The amount is more than the open balance of " + i.balance());
        Account account = db.get(Account.class, in.accountId());
        check(account.isCash() && account.isActive(), account.getName() + " is not a cash or bank account");
        Payment p = new Payment();
        p.setNumber(sequences.next("PAY"));
        p.setInvoice(i);
        p.setAccount(account);
        p.setPaymentDate(in.paymentDate());
        p.setAmount(in.amount());
        p.setMethod(in.method());
        p.setReference(in.reference());
        p.setCreatedBy(CurrentUser.name());
        payments.saveAndFlush(p);
        i.setAmountPaid(i.getAmountPaid().add(in.amount()));
        i.updateStatus();
        var draft = new Ledger.Draft(in.paymentDate(), "Payment " + p.getNumber() + " for " + i.getNumber() + " " + i.partner().getName())
                .source("PAYMENT", p.getId(), p.getNumber());
        if (i.getKind() == InvoiceKind.CUSTOMER) {
            draft.debit(account, in.amount()).credit(AccountKey.ACCOUNTS_RECEIVABLE, in.amount());
        } else {
            draft.debit(AccountKey.ACCOUNTS_PAYABLE, in.amount()).credit(account, in.amount());
        }
        ledger.post(draft);
        audit.log("PAY", "Invoice", i.getNumber(), p.getNumber() + " " + in.amount());
        return PaymentView.of(p);
    }

    public PaymentView voidPayment(Long id) {
        Payment p = db.get(Payment.class, id);
        Invoice i = db.lock(Invoice.class, p.getInvoice().getId());
        p = db.lock(Payment.class, id);
        check(!p.isVoided(), p.getNumber() + " is already void");
        p.setVoided(true);
        i.setAmountPaid(i.getAmountPaid().subtract(p.getAmount()));
        i.updateStatus();
        ledger.reverseSource("PAYMENT", p.getId(), LocalDate.now());
        audit.log("VOID", "Payment", p.getNumber());
        return PaymentView.of(p);
    }

    private InvoiceView view(Invoice i) {
        Partner p = i.partner();
        TradeOrder<?> o = i.order();
        return new InvoiceView(i.getId(), i.getNumber(), i.getKind(), p.getId(), p.getName(), p.getAddress(), p.getTaxNumber(),
                o == null ? null : o.getId(), o == null ? null : o.getNumber(), i.getExternalReference(), i.getInvoiceDate(),
                i.getDueDate(), i.getStatus(), isOverdue(i), i.getSubtotal(), i.getTax(), i.getTotal(), i.getAmountPaid(),
                i.balance(), i.getNotes(),
                i.getLines().stream().map(l -> new LineView(l.getDescription(), l.getAccount().getName(), l.getQuantity(),
                        l.getUnitPrice(), l.getDiscountPct(), l.getTaxRate(), l.getNet(), l.getTax())).toList(),
                payments.findByInvoiceOrderById(i).stream().map(PaymentView::of).toList());
    }
}
