package com.erp.hr;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import java.time.LocalDate;
import java.util.List;

public interface LeaveRequestRepository extends JpaRepository<LeaveRequest, Long> {
    @Query("""
            select r from LeaveRequest r join fetch r.employee e where lower(concat(e.firstName, ' ', e.lastName)) like :q escape '\\'
            and (:status is null or r.status = :status)""")
    Page<LeaveRequest> search(String q, LeaveRequest.Status status, Pageable page);

    /** Pending and approved requests that touch the period. */
    @Query("""
            select r from LeaveRequest r where r.employee.id = :employeeId and r.startDate <= :to and r.endDate >= :from
            and r.status in (com.erp.hr.LeaveRequest.Status.PENDING, com.erp.hr.LeaveRequest.Status.APPROVED)""")
    List<LeaveRequest> activeBetween(Long employeeId, LocalDate from, LocalDate to);
}
