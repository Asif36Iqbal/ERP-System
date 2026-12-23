package com.erp.billing;

import com.erp.common.BaseEntity;
import com.erp.common.Money;
import com.erp.partner.*;
import com.erp.trade.*;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
public class Invoice extends BaseEntity {
    private String number;
    @Enumerated(EnumType.STRING)
    private InvoiceKind kind;
    @ManyToOne(fetch = FetchType.LAZY)
    private Customer customer;
    @ManyToOne(fetch = FetchType.LAZY)
    private Supplier supplier;
    @ManyToOne(fetch = FetchType.LAZY)
    private SalesOrder salesOrder;
    @ManyToOne(fetch = FetchType.LAZY)
    private PurchaseOrder purchaseOrder;
    private String externalReference;
    private LocalDate invoiceDate;
    private LocalDate dueDate;
    @Enumerated(EnumType.STRING)
    private InvoiceStatus status = InvoiceStatus.OPEN;
    private BigDecimal subtotal = Money.ZERO;
    private BigDecimal tax = Money.ZERO;
    private BigDecimal total = Money.ZERO;
    private BigDecimal amountPaid = Money.ZERO;
    private String notes;
    @OneToMany(mappedBy = "invoice", cascade = CascadeType.ALL)
    @OrderBy("position")
    private List<InvoiceLine> lines = new ArrayList<>();

    public Partner partner() {
        return kind == InvoiceKind.CUSTOMER ? customer : supplier;
    }

    public TradeOrder<?> order() {
        return kind == InvoiceKind.CUSTOMER ? salesOrder : purchaseOrder;
    }

    public BigDecimal balance() {
        return status == InvoiceStatus.VOID ? Money.ZERO : total.subtract(amountPaid);
    }

    void updateStatus() {
        status = balance().signum() == 0 ? InvoiceStatus.PAID
                : amountPaid.signum() > 0 ? InvoiceStatus.PARTIALLY_PAID : InvoiceStatus.OPEN;
    }
}
