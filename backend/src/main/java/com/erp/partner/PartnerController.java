package com.erp.partner;

import com.erp.admin.AuditService;
import com.erp.common.*;
import jakarta.persistence.EntityManager;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
@Transactional
public class PartnerController {
    private final CustomerRepository customers;
    private final SupplierRepository suppliers;
    private final Sequences sequences;
    private final AuditService audit;
    private final JdbcClient jdbc;
    private final EntityManager em;
    private final Db db;

    public record PartnerView(Long id, String code, String name, String contactName, String email, String phone,
                              String address, String taxNumber, int paymentTermsDays, BigDecimal creditLimit,
                              boolean active, BigDecimal balance) {
    }

    public record PartnerInput(@Size(max = 30) String code, @NotBlank @Size(max = 160) String name,
                               @Size(max = 120) String contactName, @Email @Size(max = 160) String email,
                               @Size(max = 60) String phone, @Size(max = 500) String address, @Size(max = 60) String taxNumber,
                               @Min(0) @Max(365) int paymentTermsDays,
                               @PositiveOrZero @Digits(integer = 15, fraction = 2) BigDecimal creditLimit, boolean active) {
    }

    @GetMapping("/customers")
    @PreAuthorize("hasAnyAuthority('SALES_READ','CRM_READ','FINANCE_READ')")
    @Transactional(readOnly = true)
    public PageResult<PartnerView> customers(PageQuery query, @RequestParam(required = false) Boolean active) {
        return PageResult.of(customers.search(query.like(), active, query.pageable(Sort.by("name", "id"))), this::view);
    }

    @PostMapping("/customers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SALES_WRITE')")
    public PartnerView createCustomer(@Valid @RequestBody PartnerInput in) {
        return save(new Customer(), in);
    }

    @PutMapping("/customers/{id}")
    @PreAuthorize("hasAuthority('SALES_WRITE')")
    public PartnerView updateCustomer(@PathVariable Long id, @Valid @RequestBody PartnerInput in) {
        return save(db.get(Customer.class, id), in);
    }

    @DeleteMapping("/customers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('SALES_WRITE')")
    public void deleteCustomer(@PathVariable Long id) {
        delete(db.get(Customer.class, id));
    }

    @GetMapping("/suppliers")
    @PreAuthorize("hasAnyAuthority('PURCHASE_READ','FINANCE_READ')")
    @Transactional(readOnly = true)
    public PageResult<PartnerView> suppliers(PageQuery query, @RequestParam(required = false) Boolean active) {
        return PageResult.of(suppliers.search(query.like(), active, query.pageable(Sort.by("name", "id"))), this::view);
    }

    @PostMapping("/suppliers")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PURCHASE_WRITE')")
    public PartnerView createSupplier(@Valid @RequestBody PartnerInput in) {
        return save(new Supplier(), in);
    }

    @PutMapping("/suppliers/{id}")
    @PreAuthorize("hasAuthority('PURCHASE_WRITE')")
    public PartnerView updateSupplier(@PathVariable Long id, @Valid @RequestBody PartnerInput in) {
        return save(db.get(Supplier.class, id), in);
    }

    @DeleteMapping("/suppliers/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('PURCHASE_WRITE')")
    public void deleteSupplier(@PathVariable Long id) {
        delete(db.get(Supplier.class, id));
    }

    private PartnerView save(Partner p, PartnerInput in) {
        boolean isNew = p.getId() == null;
        if (in.code() != null && !in.code().isBlank()) p.setCode(in.code().trim());
        else if (isNew) p.setCode(sequences.next(p instanceof Customer ? "CUST" : "SUPP"));
        p.setName(in.name());
        p.setContactName(in.contactName());
        p.setEmail(in.email());
        p.setPhone(in.phone());
        p.setAddress(in.address());
        p.setTaxNumber(in.taxNumber());
        p.setPaymentTermsDays(in.paymentTermsDays());
        p.setActive(in.active());
        if (p instanceof Customer c) c.setCreditLimit(in.creditLimit());
        if (isNew) em.persist(p);
        em.flush();
        audit.log(isNew ? "CREATE" : "UPDATE", p.getClass().getSimpleName(), p.getCode(), p.getName());
        return view(p);
    }

    private void delete(Partner p) {
        db.delete(p);
        audit.log("DELETE", p.getClass().getSimpleName(), p.getCode(), p.getName());
    }

    private PartnerView view(Partner p) {
        String column = p instanceof Customer ? "customer_id" : "supplier_id";
        BigDecimal balance = jdbc.sql("select coalesce(sum(total - amount_paid), 0) from invoice where status <> 'VOID' and "
                + column + " = ?").param(p.getId()).query(BigDecimal.class).single();
        return new PartnerView(p.getId(), p.getCode(), p.getName(), p.getContactName(), p.getEmail(), p.getPhone(),
                p.getAddress(), p.getTaxNumber(), p.getPaymentTermsDays(),
                p instanceof Customer c ? c.getCreditLimit() : null, p.isActive(), balance);
    }
}
