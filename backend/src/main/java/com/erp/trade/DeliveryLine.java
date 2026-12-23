package com.erp.trade;

import com.erp.inventory.Product;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public class DeliveryLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    private Delivery delivery;
    @ManyToOne(fetch = FetchType.LAZY)
    private Product product;
    private BigDecimal quantity;
    /** Cost of the goods that moved. */
    private BigDecimal value;
}
