package com.erp.finance;

import com.erp.common.BaseEntity;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** A posted, balanced entry. Entries are never edited or deleted; they are corrected by a reversal. */
@Entity
@Getter
@Setter
public class JournalEntry extends BaseEntity {
    private String number;
    private LocalDate entryDate;
    private String description;
    private String sourceType;
    private Long sourceId;
    private String sourceNumber;
    @OneToOne(fetch = FetchType.LAZY)
    private JournalEntry reversalOf;
    private String createdBy;
    @OneToMany(mappedBy = "entry", cascade = CascadeType.ALL)
    @OrderBy("id")
    private List<JournalLine> lines = new ArrayList<>();
}
