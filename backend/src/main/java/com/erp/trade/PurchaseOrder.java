package com.erp.trade;

import com.erp.partner.Supplier;
import com.erp.partner.Partner;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
public class PurchaseOrder extends TradeOrder<PurchaseOrderLine> {
    @ManyToOne(fetch = FetchType.LAZY)
    private Supplier supplier;
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<PurchaseOrderLine> lines = new ArrayList<>();

    @Override
    public Partner getPartner() {
        return supplier;
    }
}
