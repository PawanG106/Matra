package com.matra.pantry;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface PantryItemRepository extends JpaRepository<PantryItem, Long> {

    @Query("""
            SELECT p
            FROM PantryItem p
            JOIN FETCH p.catalogItem
            WHERE p.userId = :userId
            ORDER BY p.createdAt DESC
            """)
    List<PantryItem> findByUserIdWithCatalog(@Param("userId") UUID userId);
}
