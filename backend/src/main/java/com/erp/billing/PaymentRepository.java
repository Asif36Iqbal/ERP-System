package com.erp.billing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface PaymentRepository extends JpaRepository<Payment, Long> {
    @Query("""
            select p from Payment p join fetch p.invoice i left join fetch i.customer c left join fetch i.supplier s
            where (lower(p.number) like :q escape '\\' or lower(i.number) like :q escape '\\'
              or lower(coalesce(c.name, s.name)) like :q escape '\\') and (:kind is null or i.kind = :kind)""")
    Page<Payment> search(String q, InvoiceKind kind, Pageable page);

    java.util.List<Payment> findByInvoiceOrderById(Invoice invoice);
}
