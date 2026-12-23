package com.erp.finance;

import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;

@Entity
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
@AllArgsConstructor(access = AccessLevel.PACKAGE)
public class JournalLine {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    @ManyToOne(fetch = FetchType.LAZY)
    private JournalEntry entry;
    @ManyToOne(fetch = FetchType.LAZY)
    private Account account;
    private BigDecimal debit;
    private BigDecimal credit;
}
