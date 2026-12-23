package com.erp.trade;

import com.erp.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Goods leaving for a customer (sales order) or arriving from a supplier (purchase order). */
@Entity
@Getter
@Setter
public class Delivery extends BaseEntity {
    private String number;
    @ManyToOne(fetch = FetchType.LAZY)
    private SalesOrder salesOrder;
    @ManyToOne(fetch = FetchType.LAZY)
    private PurchaseOrder purchaseOrder;
    private LocalDate deliveryDate;
    private String createdBy;
    @OneToMany(mappedBy = "delivery", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<DeliveryLine> lines = new ArrayList<>();
}
