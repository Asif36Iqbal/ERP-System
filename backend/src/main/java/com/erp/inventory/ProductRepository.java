package com.erp.inventory;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.*;

public interface ProductRepository extends JpaRepository<Product, Long> {
    @Query("""
            select p from Product p where (lower(p.sku) like :q escape '\\' or lower(p.name) like :q escape '\\')
            and (:active is null or p.active = :active) and (:type is null or p.type = :type)
            and (:categoryId is null or p.category.id = :categoryId)""")
    Page<Product> search(String q, Boolean active, ProductType type, Long categoryId, Pageable page);
}
