package com.erp.hr;

import com.erp.common.BaseEntity;
import jakarta.persistence.Entity;
import lombok.Getter;
import lombok.Setter;

@Entity
@Getter
@Setter
public class Department extends BaseEntity {
    private String name;
}
