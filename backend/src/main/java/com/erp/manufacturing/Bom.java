package com.erp.manufacturing;

import com.erp.common.BaseEntity;
import com.erp.inventory.Product;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Bill of materials: what is needed to make {@code outputQuantity} units of a product. */
@Entity
@Getter
@Setter
public class Bom extends BaseEntity {
    @ManyToOne(fetch = FetchType.LAZY)
    private Product product;
    private BigDecimal outputQuantity;
    /** Labour and machine cost per batch. */
    private BigDecimal overheadCost;
    private String notes;
    @OneToMany(mappedBy = "bom", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id")
    private List<BomLine> lines = new ArrayList<>();
}
