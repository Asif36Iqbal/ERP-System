package com.erp.trade;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class PurchaseOrderLine extends OrderLine {
    @ManyToOne(fetch = FetchType.LAZY)
    private PurchaseOrder order;
}
