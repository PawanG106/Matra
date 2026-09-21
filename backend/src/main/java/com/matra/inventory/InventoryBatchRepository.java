package com.matra.inventory;

import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InventoryBatchRepository extends JpaRepository<InventoryBatch, UUID> {

    interface IngredientStockProjection {
        UUID getIngredientId();

        BigDecimal getTotalRemainingGrams();
    }

    @Query("""
            SELECT b FROM InventoryBatch b
            JOIN FETCH b.ingredient
            WHERE b.userId = :userId
              AND b.status = com.matra.inventory.BatchStatus.ACTIVE
            ORDER BY b.expectedExpiryDate ASC, b.purchaseDate ASC, b.id ASC
            """)
    List<InventoryBatch> findActiveByUserIdOrderByFifo(@Param("userId") UUID userId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            SELECT b FROM InventoryBatch b
            JOIN FETCH b.ingredient
            WHERE b.userId = :userId
              AND b.ingredient.id IN :ingredientIds
              AND b.status = com.matra.inventory.BatchStatus.ACTIVE
            ORDER BY b.expectedExpiryDate ASC, b.purchaseDate ASC, b.id ASC
            """)
    List<InventoryBatch> findActiveByUserIdAndIngredientIdsForUpdate(
            @Param("userId") UUID userId,
            @Param("ingredientIds") Collection<UUID> ingredientIds
    );

    @Query("""
            SELECT b FROM InventoryBatch b
            JOIN FETCH b.ingredient
            WHERE b.id = :batchId
            """)
    Optional<InventoryBatch> findByIdWithIngredient(@Param("batchId") UUID batchId);

    @Query("""
            SELECT b.ingredient.id AS ingredientId, SUM(b.remainingGrams) AS totalRemainingGrams
            FROM InventoryBatch b
            WHERE b.userId = :userId
              AND b.status = com.matra.inventory.BatchStatus.ACTIVE
            GROUP BY b.ingredient.id
            """)
    List<IngredientStockProjection> sumActiveRemainingGramsByUserId(@Param("userId") UUID userId);
}
