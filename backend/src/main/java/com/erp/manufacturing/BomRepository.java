package com.erp.manufacturing;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

import java.util.Optional;

public interface BomRepository extends JpaRepository<Bom, Long> {
    @Query("""
            select b from Bom b join fetch b.product p where lower(p.sku) like :q escape '\\' or lower(p.name) like :q escape '\\'""")
    Page<Bom> search(String q, Pageable page);

    Optional<Bom> findByProductId(Long productId);
}
