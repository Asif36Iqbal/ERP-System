package com.erp.admin;

import com.erp.common.*;
import com.erp.security.Permission;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class AdminController {
    private final AdminService service;
    private final UserRepository users;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final EntityManager em;

    public record SettingsInput(@NotBlank @Size(max = 160) String companyName, @Size(max = 500) String address,
                                @Size(max = 60) String taxNumber, @Email @Size(max = 160) String email,
                                @Size(max = 60) String phone,
                                @NotBlank @Pattern(regexp = "[A-Z]{3}", message = "use a three-letter code such as USD") String currency,
                                LocalDate booksClosedThrough) {
    }

    public record AuditRow(Long id, Instant occurredAt, String username, String action, String entity,
                           String reference, String details) {
    }

    public record UserOption(Long id, String name) {
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('ADMIN')")
    PageResult<AdminService.UserView> users(PageQuery query) {
        return service.searchUsers(query);
    }

    /** Names only, for "owner" fields. */
    @GetMapping("/users/options")
    List<UserOption> userOptions() {
        return users.findByEnabledTrueOrderByFullName().stream().map(u -> new UserOption(u.getId(), u.getFullName())).toList();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ADMIN')")
    AdminService.UserView createUser(@Valid @RequestBody AdminService.UserInput in) {
        return service.saveUser(null, in);
    }

    @PutMapping("/users/{id}")
    @PreAuthorize("hasAuthority('ADMIN')")
    AdminService.UserView updateUser(@PathVariable Long id, @Valid @RequestBody AdminService.UserInput in) {
        return service.saveUser(id, in);
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('ADMIN')")
    List<AdminService.RoleView> roles() {
        return service.listRoles();
    }

    @GetMapping("/roles/permissions")
    @PreAuthorize("hasAuthority('ADMIN')")
    Permission[] permissions() {
        return Permission.values();
    }

    @PostMapping("/roles")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ADMIN')")
    AdminService.RoleView createRole(@Valid @RequestBody AdminService.RoleInput in) {
        return service.saveRole(null, in);
    }

    @PutMapping("/roles/{id}")
    @PreAuthorize("hasAuthority('ADMIN')")
    AdminService.RoleView updateRole(@PathVariable Long id, @Valid @RequestBody AdminService.RoleInput in) {
        return service.saveRole(id, in);
    }

    @DeleteMapping("/roles/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('ADMIN')")
    void deleteRole(@PathVariable Long id) {
        service.deleteRole(id);
    }

    @GetMapping("/audit")
    @PreAuthorize("hasAuthority('ADMIN')")
    PageResult<AuditRow> audit(PageQuery query) {
        var page = query.newestFirst();
        String where = """
                 from audit_log where lower(username) like :q or lower(action) like :q
                 or lower(entity) like :q or lower(coalesce(reference, '')) like :q""";
        long total = jdbc.sql("select count(*)" + where).param("q", query.like()).query(Long.class).single();
        List<AuditRow> rows = jdbc.sql("select *" + where + " order by id desc limit :limit offset :offset")
                .param("q", query.like()).param("limit", page.getPageSize()).param("offset", page.getOffset())
                .query((rs, n) -> new AuditRow(rs.getLong("id"), rs.getTimestamp("occurred_at").toInstant(),
                        rs.getString("username"), rs.getString("action"), rs.getString("entity"),
                        rs.getString("reference"), rs.getString("details"))).list();
        return new PageResult<>(rows, page.getPageNumber(), page.getPageSize(), total);
    }

    @GetMapping("/settings")
    CompanySettings settings() {
        return em.find(CompanySettings.class, (short) 1);
    }

    @PutMapping("/settings")
    @PreAuthorize("hasAuthority('ADMIN')")
    @Transactional
    public CompanySettings saveSettings(@Valid @RequestBody SettingsInput in) {
        CompanySettings s = em.find(CompanySettings.class, (short) 1);
        s.setCompanyName(in.companyName());
        s.setAddress(in.address());
        s.setTaxNumber(in.taxNumber());
        s.setEmail(in.email());
        s.setPhone(in.phone());
        s.setCurrency(in.currency());
        s.setBooksClosedThrough(in.booksClosedThrough());
        audit.log("UPDATE", "Settings", in.companyName(), "Books closed through " + in.booksClosedThrough());
        return s;
    }
}
