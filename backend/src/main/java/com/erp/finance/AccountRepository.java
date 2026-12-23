package com.erp.finance;

import org.springframework.data.jpa.repository.JpaRepository;

public interface AccountRepository extends JpaRepository<Account, Long> {
    Account findBySystemKey(AccountKey key);

    Account findByCode(String code);
}
