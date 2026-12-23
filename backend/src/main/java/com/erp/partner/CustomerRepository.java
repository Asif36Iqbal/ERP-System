package com.erp.partner;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface CustomerRepository extends JpaRepository<Customer, Long> {
    @Query("""
            select p from Customer p where (lower(p.code) like :q escape '\\' or lower(p.name) like :q escape '\\'
            or lower(p.email) like :q escape '\\') and (:active is null or p.active = :active)""")
    Page<Customer> search(String q, Boolean active, Pageable page);
}
