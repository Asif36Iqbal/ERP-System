package com.erp.inventory;

import com.erp.common.BaseEntity;
import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class Warehouse extends BaseEntity {
    private String code;
    private String name;
    private String address;
    private boolean active = true;
}
