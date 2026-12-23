package com.erp.finance;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import java.util.List;

public interface JournalRepository extends JpaRepository<JournalEntry, Long> {
    @Query("""
            select e from JournalEntry e where (lower(e.number) like :q escape '\\' or lower(e.description) like :q escape '\\'
            or lower(e.sourceNumber) like :q escape '\\') and (:source is null or e.sourceType = :source)""")
    Page<JournalEntry> search(String q, String source, Pageable page);

    boolean existsByReversalOf(JournalEntry entry);

    @Query("""
            select e from JournalEntry e where e.sourceType = :type and e.sourceId = :id and e.reversalOf is null
            and not exists (select 1 from JournalEntry r where r.reversalOf = e)""")
    List<JournalEntry> findActive(String type, Long id);
}
