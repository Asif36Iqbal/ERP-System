package com.erp.partner;

import com.erp.common.BaseEntity;
import jakarta.persistence.MappedSuperclass;
import lombok.Getter;
import lombok.Setter;

/** Fields that customers and suppliers have in common. */
@MappedSuperclass
@Getter
@Setter
public abstract class Partner extends BaseEntity {
    private String code;
    private String name;
    private String contactName;
    private String email;
    private String phone;
    private String address;
    private String taxNumber;
    private int paymentTermsDays = 30;
    private boolean active = true;
}
