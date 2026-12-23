package com.erp.finance;

import com.erp.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class Account extends BaseEntity {
    private String code;
    private String name;
    @Enumerated(EnumType.STRING)
    private AccountType type;
    @Enumerated(EnumType.STRING)
    private AccountKey systemKey;
    /** Balance is explained by documents (invoices, stock, ...), so manual entries are not allowed. */
    private boolean control;
    /** Can be used to receive and make payments. */
    private boolean cash;
    private boolean active = true;
}
