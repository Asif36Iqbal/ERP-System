package com.erp.trade;

import com.erp.partner.Customer;
import com.erp.partner.Partner;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
public class SalesOrder extends TradeOrder<SalesOrderLine> {
    @ManyToOne(fetch = FetchType.LAZY)
    private Customer customer;
    @OneToMany(mappedBy = "order", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position")
    private List<SalesOrderLine> lines = new ArrayList<>();

    @Override
    public Partner getPartner() {
        return customer;
    }
}
