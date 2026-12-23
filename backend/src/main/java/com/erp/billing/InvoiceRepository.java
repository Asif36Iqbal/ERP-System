package com.erp.billing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {
    @Query("""
            select i from Invoice i left join fetch i.customer c left join fetch i.supplier s where i.kind = :kind
            and (lower(i.number) like :q escape '\\' or lower(coalesce(c.name, s.name)) like :q escape '\\'
              or lower(i.externalReference) like :q escape '\\')
            and (:status is null or i.status = :status)
            and (:overdue = false or (i.dueDate < current_date and i.status in (com.erp.billing.InvoiceStatus.OPEN, com.erp.billing.InvoiceStatus.PARTIALLY_PAID)))
            and (:partnerId is null or c.id = :partnerId or s.id = :partnerId)""")
    Page<Invoice> search(InvoiceKind kind, String q, InvoiceStatus status, boolean overdue, Long partnerId, Pageable page);
}
