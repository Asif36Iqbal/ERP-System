package com.erp.hr;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;

@Entity
@Getter
@Setter
public class Payslip {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    private PayrollRun run;
    @ManyToOne(fetch = FetchType.LAZY)
    private Employee employee;
    private int workingDays;
    private int employedDays;
    private int unpaidDays;
    private BigDecimal basic;
    private BigDecimal allowance;
    private BigDecimal leaveDeduction;
    private BigDecimal gross;
    private BigDecimal tax;
    private BigDecimal net;
}
