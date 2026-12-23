package com.erp.crm;

import com.erp.admin.AppUser;
import com.erp.common.BaseEntity;
import com.erp.partner.Customer;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Getter
@Setter
public class Lead extends BaseEntity {
    private String title;
    private String company;
    private String contactName;
    private String email;
    private String phone;
    private String source;
    @Enumerated(EnumType.STRING)
    private LeadStage stage;
    private BigDecimal estimatedValue;
    private LocalDate expectedClose;
    @ManyToOne(fetch = FetchType.LAZY)
    private AppUser owner;
    /** Set when the lead has been turned into a customer. */
    @ManyToOne(fetch = FetchType.LAZY)
    private Customer customer;
    private String notes;
}
