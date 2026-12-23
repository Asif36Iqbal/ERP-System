package com.erp.manufacturing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface WorkOrderRepository extends JpaRepository<WorkOrder, Long> {
    @Query("""
            select w from WorkOrder w join fetch w.product p where (lower(w.number) like :q escape '\\' or lower(p.name) like :q escape '\\')
            and (:status is null or w.status = :status)""")
    Page<WorkOrder> search(String q, WorkOrderStatus status, Pageable page);
}
