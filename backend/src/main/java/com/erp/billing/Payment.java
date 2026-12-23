package com.erp.billing;

import com.erp.common.BaseEntity;
import com.erp.finance.Account;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Getter
@Setter
public class Payment extends BaseEntity {
    private String number;
    @ManyToOne(fetch = FetchType.LAZY)
    private Invoice invoice;
    @ManyToOne(fetch = FetchType.LAZY)
    private Account account;
    private LocalDate paymentDate;
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private PaymentMethod method;
    private String reference;
    private boolean voided;
    private String createdBy;
}
