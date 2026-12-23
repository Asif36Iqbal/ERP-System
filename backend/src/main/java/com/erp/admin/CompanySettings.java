package com.erp.admin;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

/** The single row of company-wide settings. */
@Entity
@Getter
@Setter
public class CompanySettings {
    @Id
    private short id = 1;
    private String companyName;
    private String address;
    private String taxNumber;
    private String email;
    private String phone;
    private String currency;
    /** No journal entry may be dated on or before this day. */
    private LocalDate booksClosedThrough;
}
