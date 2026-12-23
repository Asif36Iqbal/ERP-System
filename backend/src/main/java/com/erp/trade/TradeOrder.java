package com.erp.trade;

import com.erp.common.BaseEntity;
import com.erp.inventory.Warehouse;
import com.erp.partner.Partner;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** What sales orders and purchase orders have in common. */
@MappedSuperclass
@Getter
@Setter
public abstract class TradeOrder<L extends OrderLine> extends BaseEntity {
    private String number;
    @ManyToOne(fetch = FetchType.LAZY)
    private Warehouse warehouse;
    private LocalDate orderDate;
    private LocalDate expectedDate;
    @Enumerated(EnumType.STRING)
    private OrderStatus status = OrderStatus.DRAFT;
    private BigDecimal subtotal;
    private BigDecimal tax;
    private BigDecimal total;
    private String notes;

    public abstract Partner getPartner();

    public abstract List<L> getLines();
}
