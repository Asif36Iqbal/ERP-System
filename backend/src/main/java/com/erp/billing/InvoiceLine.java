package com.erp.billing;

import com.erp.finance.Account;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Getter
@Setter
public class InvoiceLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    private Invoice invoice;
    private int position;
    @ManyToOne(fetch = FetchType.LAZY)
    private Account account;
    /** The sales or purchase order line that is invoiced; null on manual invoices. */
    private Long orderLineId;
    private String description;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal discountPct;
    private BigDecimal taxRate;
    private BigDecimal net;
    private BigDecimal tax;
}
