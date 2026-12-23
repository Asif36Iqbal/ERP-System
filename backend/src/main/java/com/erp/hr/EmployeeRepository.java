package com.erp.hr;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import java.time.LocalDate;
import java.util.List;

public interface EmployeeRepository extends JpaRepository<Employee, Long> {
    @Query("""
            select e from Employee e left join fetch e.department d where (lower(e.code) like :q escape '\\'
              or lower(concat(e.firstName, ' ', e.lastName)) like :q escape '\\' or lower(e.jobTitle) like :q escape '\\')
            and (:departmentId is null or d.id = :departmentId)
            and (:active is null or (:active = true and (e.terminationDate is null or e.terminationDate >= current_date))
              or (:active = false and e.terminationDate < current_date))""")
    Page<Employee> search(String q, Long departmentId, Boolean active, Pageable page);

    /** Everyone employed for at least one day of the period. */
    @Query("""
            select e from Employee e where e.hireDate <= :to and (e.terminationDate is null or e.terminationDate >= :from)
            order by e.firstName, e.lastName, e.id""")
    List<Employee> employedBetween(LocalDate from, LocalDate to);
}
