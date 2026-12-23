package com.erp.manufacturing;

import com.erp.common.Money;
import com.erp.inventory.Product;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Getter
@Setter
public class WorkOrderComponent {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    private WorkOrder workOrder;
    @ManyToOne(fetch = FetchType.LAZY)
    private Product product;
    private BigDecimal quantity;
    private BigDecimal cost = Money.ZERO;
}
