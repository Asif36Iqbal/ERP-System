package com.erp.admin;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import java.util.List;
import java.util.Optional;

public interface UserRepository extends JpaRepository<AppUser, Long> {
    Optional<AppUser> findByUsername(String username);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from AppUser u where u.username = :username")
    Optional<AppUser> findForLogin(String username);

    @Query("select u from AppUser u where lower(u.username) like :q escape '\\' or lower(u.fullName) like :q escape '\\'")
    Page<AppUser> search(String q, Pageable page);

    List<AppUser> findByEnabledTrueOrderByFullName();

    @Query("""
            select count(distinct u) from AppUser u join u.roles r join r.permissions p
            where u.enabled = true and p = com.erp.security.Permission.ADMIN""")
    long countActiveAdmins();
}
