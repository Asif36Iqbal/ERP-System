package com.erp.partner;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {
    @Query("""
            select p from Supplier p where (lower(p.code) like :q escape '\\' or lower(p.name) like :q escape '\\'
            or lower(p.email) like :q escape '\\') and (:active is null or p.active = :active)""")
    Page<Supplier> search(String q, Boolean active, Pageable page);
}
