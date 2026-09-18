package com.matra.inventory;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryBatchRepository extends JpaRepository<InventoryBatch, UUID> {

    @Query("""
            SELECT b FROM InventoryBatch b
            JOIN FETCH b.ingredient
            WHERE b.userId = :userId
              AND b.status = com.matra.inventory.BatchStatus.ACTIVE
            ORDER BY b.expectedExpiryDate ASC, b.purchaseDate ASC, b.id ASC
            """)
    List<InventoryBatch> findActiveByUserIdOrderByFifo(@Param("userId") UUID userId);

    @Query("""
            SELECT b FROM InventoryBatch b
            JOIN FETCH b.ingredient
            WHERE b.id = :batchId
            """)
    Optional<InventoryBatch> findByIdWithIngredient(@Param("batchId") UUID batchId);
}
