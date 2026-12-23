package com.erp.trade;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface PurchaseOrderRepository extends JpaRepository<PurchaseOrder, Long> {
    @Query("""
            select o from PurchaseOrder o join fetch o.supplier p where (lower(o.number) like :q escape '\\' or lower(p.name) like :q escape '\\')
            and (:status is null or o.status = :status) and (:partnerId is null or p.id = :partnerId)""")
    Page<PurchaseOrder> search(String q, OrderStatus status, Long partnerId, Pageable page);
}
