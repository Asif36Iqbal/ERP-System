package com.erp.hr;

import com.erp.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Getter
@Setter
public class LeaveRequest extends BaseEntity {
    public enum Type {ANNUAL, SICK, UNPAID, OTHER}

    public enum Status {PENDING, APPROVED, REJECTED, CANCELLED}

    @ManyToOne(fetch = FetchType.LAZY)
    private Employee employee;
    @Enumerated(EnumType.STRING)
    private Type type;
    private LocalDate startDate;
    private LocalDate endDate;
    /** Working days in the period. */
    private int days;
    @Enumerated(EnumType.STRING)
    private Status status = Status.PENDING;
    private String reason;
    private String decidedBy;
}
