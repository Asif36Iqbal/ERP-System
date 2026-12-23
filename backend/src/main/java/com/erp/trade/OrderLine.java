package com.erp.trade;

import com.erp.common.Money;
import com.erp.inventory.Product;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@MappedSuperclass
@Getter
@Setter
public abstract class OrderLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private int position;
    @ManyToOne(fetch = FetchType.LAZY)
    private Product product;
    private String description;
    private BigDecimal quantity;
    private BigDecimal unitPrice;
    private BigDecimal discountPct;
    private BigDecimal taxRate;
    private BigDecimal fulfilledQty = BigDecimal.ZERO;
    private BigDecimal invoicedQty = BigDecimal.ZERO;
    private BigDecimal invoicedNet = Money.ZERO;

    public BigDecimal net(BigDecimal forQuantity) {
        return Money.net(forQuantity, unitPrice, discountPct);
    }

    public BigDecimal net() {
        return net(quantity);
    }

    public BigDecimal tax() {
        return Money.percent(net(), taxRate);
    }

    public BigDecimal openQty() {
        return quantity.subtract(fulfilledQty);
    }

    public BigDecimal uninvoicedQty() {
        return fulfilledQty.subtract(invoicedQty);
    }
}
