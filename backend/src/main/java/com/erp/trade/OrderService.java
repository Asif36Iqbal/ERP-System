package com.erp.trade;

import com.erp.admin.AuditService;
import com.erp.billing.*;
import com.erp.common.*;
import com.erp.finance.Ledger;
import com.erp.inventory.*;
import com.erp.partner.Partner;
import com.erp.security.CurrentUser;
import com.erp.trade.OrderDtos.*;
import jakarta.persistence.EntityManager;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.*;
import java.util.stream.Collectors;

import static com.erp.common.BusinessException.check;

/**
 * Life cycle shared by sales and purchase orders:
 * draft, confirmed, (partly) delivered, invoiced for what was delivered.
 */
@Transactional
public abstract class OrderService<O extends TradeOrder<L>, L extends OrderLine> {
    @Autowired
    protected Db db;
    @Autowired
    protected EntityManager em;
    @Autowired
    protected Sequences sequences;
    @Autowired
    protected StockService stock;
    @Autowired
    protected Ledger ledger;
    @Autowired
    protected AuditService audit;
    @Autowired
    protected InvoiceService invoices;

    private final Class<O> type;
    private final String label;
    private final String orderPrefix;
    private final String deliveryPrefix;
    /** Name of the reference to the order in {@link Delivery} and {@link Invoice}. */
    private final String reference;

    protected OrderService(Class<O> type, String label, String orderPrefix, String deliveryPrefix, String reference) {
        this.type = type;
        this.label = label;
        this.orderPrefix = orderPrefix;
        this.deliveryPrefix = deliveryPrefix;
        this.reference = reference;
    }

    protected abstract O newOrder();

    protected abstract L newLine(O order);

    protected abstract Partner findPartner(Long id);

    protected abstract void setPartner(O order, Partner partner);

    protected abstract void beforeConfirm(O order);

    protected abstract void link(Delivery delivery, O order);

    /** Moves stock for one line, adds the postings and returns the value that moved. */
    protected abstract BigDecimal deliverLine(O order, L line, BigDecimal quantity, StockService.Ref ref, Ledger.Draft draft);

    protected abstract Invoice createInvoice(O order, InvoiceInput in);

    @Transactional(readOnly = true)
    public OrderView get(Long id) {
        return view(db.get(type, id));
    }

    public OrderView create(OrderInput in) {
        O o = newOrder();
        o.setNumber(sequences.next(orderPrefix));
        apply(o, in);
        em.persist(o);
        em.flush();
        audit.log("CREATE", label, o.getNumber());
        return view(o);
    }

    public OrderView update(Long id, OrderInput in) {
        O o = db.lock(type, id);
        check(o.getStatus() == OrderStatus.DRAFT, "Only a draft can be edited");
        apply(o, in);
        em.flush();
        audit.log("UPDATE", label, o.getNumber());
        return view(o);
    }

    private void apply(O o, OrderInput in) {
        Partner partner = findPartner(in.partnerId());
        check(partner.isActive(), partner.getName() + " is not active");
        Warehouse warehouse = db.get(Warehouse.class, in.warehouseId());
        check(warehouse.isActive(), warehouse.getName() + " is not active");
        check(in.expectedDate() == null || !in.expectedDate().isBefore(in.orderDate()),
                "The expected date cannot be before the order date");
        setPartner(o, partner);
        o.setWarehouse(warehouse);
        o.setOrderDate(in.orderDate());
        o.setExpectedDate(in.expectedDate());
        o.setNotes(in.notes());
        o.getLines().clear();
        BigDecimal subtotal = Money.ZERO, tax = Money.ZERO;
        int position = 0;
        for (LineInput li : in.lines()) {
            Product p = db.get(Product.class, li.productId());
            check(p.isActive(), p.getName() + " is not active");
            L l = newLine(o);
            l.setPosition(position++);
            l.setProduct(p);
            l.setDescription(li.description() == null || li.description().isBlank() ? p.getName() : li.description());
            l.setQuantity(li.quantity());
            l.setUnitPrice(li.unitPrice());
            l.setDiscountPct(Money.orZero(li.discountPct()));
            l.setTaxRate(li.taxRate() == null ? p.getTaxRate() : li.taxRate());
            o.getLines().add(l);
            subtotal = subtotal.add(l.net());
            tax = tax.add(l.tax());
        }
        o.setSubtotal(subtotal);
        o.setTax(tax);
        o.setTotal(subtotal.add(tax));
    }

    public OrderView confirm(Long id) {
        O o = db.lock(type, id);
        check(o.getStatus() == OrderStatus.DRAFT, "Only a draft can be confirmed");
        beforeConfirm(o);
        return changeStatus(o, OrderStatus.CONFIRMED, "CONFIRM");
    }

    public OrderView cancel(Long id) {
        O o = db.lock(type, id);
        check(o.getStatus() == OrderStatus.DRAFT || o.getStatus() == OrderStatus.CONFIRMED,
                "An order with deliveries cannot be cancelled; close it instead");
        return changeStatus(o, OrderStatus.CANCELLED, "CANCEL");
    }

    public OrderView close(Long id) {
        O o = db.lock(type, id);
        check(o.getStatus() == OrderStatus.PARTIALLY_FULFILLED, "Only a partly delivered order can be closed");
        return changeStatus(o, OrderStatus.CLOSED, "CLOSE");
    }

    private OrderView changeStatus(O o, OrderStatus status, String action) {
        o.setStatus(status);
        audit.log(action, label, o.getNumber());
        return view(o);
    }

    public OrderView fulfil(Long id, FulfilInput in) {
        O o = db.lock(type, id);
        check(o.getStatus().open(), "Only a confirmed order can be delivered");
        Map<Long, L> lines = o.getLines().stream().collect(Collectors.toMap(OrderLine::getId, l -> l));
        Set<Long> seen = new HashSet<>();
        for (FulfilLine f : in.lines()) {
            check(lines.containsKey(f.lineId()) && seen.add(f.lineId()), "The delivery does not match the order lines");
        }
        List<FulfilLine> wanted = in.lines().stream().filter(f -> f.quantity().signum() > 0)
                .sorted(Comparator.comparing((FulfilLine f) -> lines.get(f.lineId()).getProduct().getId())).toList();
        check(!wanted.isEmpty(), "Enter a quantity for at least one line");

        Delivery d = new Delivery();
        d.setNumber(sequences.next(deliveryPrefix));
        d.setDeliveryDate(in.date());
        d.setCreatedBy(CurrentUser.name());
        link(d, o);
        em.persist(d);
        boolean sale = d.getSalesOrder() != null;
        var ref = new StockService.Ref(sale ? MovementType.SHIPMENT : MovementType.RECEIPT, in.date(), d.getNumber(), o.getNumber());
        var draft = new Ledger.Draft(in.date(), (sale ? "Shipment " : "Receipt ") + d.getNumber() + " for " + o.getNumber())
                .source("DELIVERY", d.getId(), d.getNumber());
        ledger.checkOpen(in.date());
        for (FulfilLine f : wanted) {
            L l = lines.get(f.lineId());
            check(f.quantity().compareTo(l.openQty()) <= 0, "Only %s of %s are still open".formatted(
                    Money.plain(l.openQty()), l.getProduct().getName()));
            BigDecimal value = deliverLine(o, l, f.quantity(), ref, draft);
            l.setFulfilledQty(l.getFulfilledQty().add(f.quantity()));
            d.getLines().add(new DeliveryLine(null, d, l.getProduct(), f.quantity(), value));
        }
        ledger.post(draft);
        boolean done = o.getLines().stream().allMatch(l -> l.openQty().signum() == 0);
        o.setStatus(done ? OrderStatus.FULFILLED : OrderStatus.PARTIALLY_FULFILLED);
        em.flush();
        audit.log(sale ? "SHIP" : "RECEIVE", label, o.getNumber(), d.getNumber());
        return view(o);
    }

    /** Invoices everything that was delivered and not invoiced yet. */
    public Long invoice(Long id, InvoiceInput in) {
        O o = db.lock(type, id);
        check(o.getLines().stream().anyMatch(l -> l.uninvoicedQty().signum() > 0), "There is nothing to invoice yet");
        Invoice invoice = createInvoice(o, in);
        audit.log("INVOICE", label, o.getNumber(), invoice.getNumber());
        return invoice.getId();
    }

    private OrderView view(O o) {
        List<DeliveryView> deliveries = em.createQuery(
                        "select d from Delivery d where d." + reference + ".id = :id order by d.id", Delivery.class)
                .setParameter("id", o.getId()).getResultStream().map(DeliveryView::of).toList();
        List<InvoiceRef> bills = em.createQuery(
                        "select i from Invoice i where i." + reference + ".id = :id order by i.id", Invoice.class)
                .setParameter("id", o.getId()).getResultStream()
                .map(i -> new InvoiceRef(i.getId(), i.getNumber(), i.getInvoiceDate(), i.getStatus(), i.getTotal())).toList();
        return new OrderView(o.getId(), o.getNumber(), o.getPartner().getId(), o.getPartner().getName(),
                o.getWarehouse().getId(), o.getWarehouse().getName(), o.getOrderDate(), o.getExpectedDate(), o.getStatus(),
                o.getSubtotal(), o.getTax(), o.getTotal(), o.getNotes(),
                o.getLines().stream().anyMatch(l -> l.uninvoicedQty().signum() > 0),
                o.getLines().stream().map(LineView::of).toList(), deliveries, bills);
    }
}
