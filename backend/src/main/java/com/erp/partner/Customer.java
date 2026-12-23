package com.erp.partner;

import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Getter
@Setter
public class Customer extends Partner {
    /** Null means no limit. */
    private BigDecimal creditLimit;
}
