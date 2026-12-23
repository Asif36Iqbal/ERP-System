package com.erp.hr;

import com.erp.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Getter
@Setter
public class Employee extends BaseEntity {
    private String code;
    private String firstName;
    private String lastName;
    private String email;
    private String phone;
    @ManyToOne(fetch = FetchType.LAZY)
    private Department department;
    private String jobTitle;
    private LocalDate hireDate;
    /** Last day of employment; null while employed. */
    private LocalDate terminationDate;
    private BigDecimal monthlySalary;
    private BigDecimal monthlyAllowance;
    /** Percentage withheld from gross pay. */
    private BigDecimal taxRate;
    private int annualLeaveDays;

    public String fullName() {
        return firstName + " " + lastName;
    }

    public boolean employedOn(LocalDate day) {
        return !day.isBefore(hireDate) && (terminationDate == null || !day.isAfter(terminationDate));
    }
}
