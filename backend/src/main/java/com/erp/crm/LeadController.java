package com.erp.crm;

import com.erp.admin.AppUser;
import com.erp.admin.AuditService;
import com.erp.common.*;
import com.erp.partner.Customer;
import com.erp.security.CurrentUser;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

import static com.erp.common.BusinessException.check;

@RestController
@RequestMapping("/api/leads")
@RequiredArgsConstructor
@Transactional
public class LeadController {
    private static final int BOARD_LIMIT = 500;
    private final EntityManager em;
    private final JdbcClient jdbc;
    private final Sequences sequences;
    private final AuditService audit;
    private final Db db;

    public enum ActivityType {CALL, EMAIL, MEETING, NOTE}

    public record LeadInput(@NotBlank @Size(max = 160) String title, @NotBlank @Size(max = 160) String company,
                            @Size(max = 120) String contactName, @Email @Size(max = 160) String email, @Size(max = 60) String phone,
                            @Size(max = 60) String source, @NotNull LeadStage stage,
                            @NotNull @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal estimatedValue,
                            LocalDate expectedClose, Long ownerId, @Size(max = 2000) String notes) {
    }

    public record StageInput(@NotNull LeadStage stage) {
    }

    public record ActivityInput(@NotNull ActivityType type, @NotBlank @Size(max = 1000) String note) {
    }

    public record ActivityView(Long id, Instant createdAt, ActivityType type, String note, String createdBy) {
    }

    public record LeadView(Long id, String title, String company, String contactName, String email, String phone, String source,
                           LeadStage stage, BigDecimal estimatedValue, LocalDate expectedClose, Long ownerId, String ownerName,
                           Long customerId, String notes) {
        static LeadView of(Lead l) {
            return new LeadView(l.getId(), l.getTitle(), l.getCompany(), l.getContactName(), l.getEmail(), l.getPhone(),
                    l.getSource(), l.getStage(), l.getEstimatedValue(), l.getExpectedClose(),
                    l.getOwner() == null ? null : l.getOwner().getId(), l.getOwner() == null ? null : l.getOwner().getFullName(),
                    l.getCustomer() == null ? null : l.getCustomer().getId(), l.getNotes());
        }
    }

    /** All leads for the pipeline board, most recently changed first. */
    @GetMapping
    @PreAuthorize("hasAuthority('CRM_READ')")
    @Transactional(readOnly = true)
    public List<LeadView> list(PageQuery query) {
        return em.createQuery("""
                        select l from Lead l left join fetch l.owner where lower(l.title) like :q escape '\\'
                        or lower(l.company) like :q escape '\\' order by l.updatedAt desc""", Lead.class)
                .setParameter("q", query.like()).setMaxResults(BOARD_LIMIT).getResultStream().map(LeadView::of).toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CRM_WRITE')")
    public LeadView create(@Valid @RequestBody LeadInput in) {
        return save(new Lead(), in);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAuthority('CRM_WRITE')")
    public LeadView update(@PathVariable Long id, @Valid @RequestBody LeadInput in) {
        return save(db.lock(Lead.class, id), in);
    }

    private LeadView save(Lead l, LeadInput in) {
        boolean isNew = l.getId() == null;
        l.setTitle(in.title());
        l.setCompany(in.company());
        l.setContactName(in.contactName());
        l.setEmail(in.email());
        l.setPhone(in.phone());
        l.setSource(in.source());
        l.setStage(in.stage());
        l.setEstimatedValue(in.estimatedValue());
        l.setExpectedClose(in.expectedClose());
        l.setOwner(db.getOptional(AppUser.class, in.ownerId()));
        l.setNotes(in.notes());
        if (isNew) em.persist(l);
        em.flush();
        audit.log(isNew ? "CREATE" : "UPDATE", "Lead", l.getTitle());
        return LeadView.of(l);
    }

    @PutMapping("/{id}/stage")
    @PreAuthorize("hasAuthority('CRM_WRITE')")
    public LeadView move(@PathVariable Long id, @Valid @RequestBody StageInput in) {
        Lead l = db.lock(Lead.class, id);
        l.setStage(in.stage());
        audit.log("STAGE", "Lead", l.getTitle(), in.stage().name());
        return LeadView.of(l);
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('CRM_WRITE')")
    public void delete(@PathVariable Long id) {
        Lead l = db.get(Lead.class, id);
        db.delete(l);
        audit.log("DELETE", "Lead", l.getTitle());
    }

    /** Marks the lead as won and creates a customer from it. */
    @PostMapping("/{id}/convert")
    @PreAuthorize("hasAuthority('CRM_WRITE')")
    public LeadView convert(@PathVariable Long id) {
        Lead l = db.lock(Lead.class, id);
        check(l.getCustomer() == null, "This lead is already a customer");
        Customer c = new Customer();
        c.setCode(sequences.next("CUST"));
        c.setName(l.getCompany());
        c.setContactName(l.getContactName());
        c.setEmail(l.getEmail());
        c.setPhone(l.getPhone());
        em.persist(c);
        l.setCustomer(c);
        l.setStage(LeadStage.WON);
        audit.log("CONVERT", "Lead", l.getTitle(), c.getCode());
        return LeadView.of(l);
    }

    @GetMapping("/{id}/activities")
    @PreAuthorize("hasAuthority('CRM_READ')")
    @Transactional(readOnly = true)
    public List<ActivityView> activities(@PathVariable Long id) {
        return jdbc.sql("select * from lead_activity where lead_id = ? order by id desc").param(id)
                .query((rs, n) -> new ActivityView(rs.getLong("id"), rs.getTimestamp("created_at").toInstant(),
                        ActivityType.valueOf(rs.getString("type")), rs.getString("note"), rs.getString("created_by"))).list();
    }

    @PostMapping("/{id}/activities")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('CRM_WRITE')")
    public void addActivity(@PathVariable Long id, @Valid @RequestBody ActivityInput in) {
        db.get(Lead.class, id);
        jdbc.sql("insert into lead_activity (lead_id, type, note, created_by) values (?, ?, ?, ?)")
                .params(id, in.type().name(), in.note(), CurrentUser.name()).update();
    }
}
