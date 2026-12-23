package com.erp.hr;

import com.erp.common.BaseEntity;
import com.erp.common.Money;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

@Entity
@Getter
@Setter
public class PayrollRun extends BaseEntity {
    public enum Status {DRAFT, POSTED, PAID}

    private String number;
    /** First day of the month. */
    private LocalDate periodStart;
    @Enumerated(EnumType.STRING)
    private Status status = Status.DRAFT;
    private BigDecimal gross = Money.ZERO;
    private BigDecimal tax = Money.ZERO;
    private BigDecimal net = Money.ZERO;
    private LocalDate paidOn;
    @OneToMany(mappedBy = "run", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<Payslip> payslips = new ArrayList<>();
}
