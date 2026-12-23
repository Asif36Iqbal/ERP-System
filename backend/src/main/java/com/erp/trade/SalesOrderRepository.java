package com.erp.trade;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface SalesOrderRepository extends JpaRepository<SalesOrder, Long> {
    @Query("""
            select o from SalesOrder o join fetch o.customer p where (lower(o.number) like :q escape '\\' or lower(p.name) like :q escape '\\')
            and (:status is null or o.status = :status) and (:partnerId is null or p.id = :partnerId)""")
    Page<SalesOrder> search(String q, OrderStatus status, Long partnerId, Pageable page);
}
