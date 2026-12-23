package com.erp.manufacturing;

import com.erp.common.*;
import com.erp.inventory.*;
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
public class WorkOrder extends BaseEntity {
    private String number;
    @ManyToOne(fetch = FetchType.LAZY)
    private Product product;
    @ManyToOne(fetch = FetchType.LAZY)
    private Warehouse warehouse;
    private BigDecimal quantity;
    private BigDecimal producedQty = BigDecimal.ZERO;
    @Enumerated(EnumType.STRING)
    private WorkOrderStatus status = WorkOrderStatus.PLANNED;
    private LocalDate plannedStart;
    private LocalDate plannedEnd;
    private LocalDate completedOn;
    /** Cost of the components that were issued. */
    private BigDecimal materialCost = Money.ZERO;
    private BigDecimal overheadCost = Money.ZERO;
    private String notes;
    /** Copied from the bill of materials, so later changes to it do not affect this order. */
    @OneToMany(mappedBy = "workOrder", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<WorkOrderComponent> components = new ArrayList<>();
}
