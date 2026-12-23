package com.erp.inventory;

import com.erp.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.math.RoundingMode;

@Entity
@Getter
@Setter
public class Product extends BaseEntity {
    private String sku;
    private String name;
    private String description;
    @ManyToOne(fetch = FetchType.LAZY)
    private Category category;
    @Enumerated(EnumType.STRING)
    private ProductType type;
    private String unit;
    private BigDecimal salePrice;
    private BigDecimal purchasePrice;
    private BigDecimal taxRate;
    private BigDecimal reorderLevel;
    private boolean active = true;
    /** Quantity and value over all warehouses. Only {@link StockService} changes them. */
    private BigDecimal onHand = BigDecimal.ZERO;
    private BigDecimal stockValue = BigDecimal.ZERO;

    public BigDecimal averageCost() {
        return onHand.signum() == 0 ? BigDecimal.ZERO : stockValue.divide(onHand, 4, RoundingMode.HALF_UP);
    }

    public boolean isGoods() {
        return type == ProductType.GOODS;
    }
}
