package com.matra.grocery;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface GroceryItemRepository extends JpaRepository<GroceryItem, UUID> {

    List<GroceryItem> findByUserIdOrderByCreatedAtDesc(UUID userId);

    @Query("""
            SELECT g FROM GroceryItem g
            WHERE g.userId = :userId
            ORDER BY g.isPurchased ASC, g.createdAt DESC
            """)
    List<GroceryItem> findAllOrderedForUser(@Param("userId") UUID userId);

    boolean existsByUserIdAndIngredientIdAndIsPurchasedFalse(UUID userId, UUID ingredientId);

    Optional<GroceryItem> findFirstByUserIdAndIngredientIdAndIsPurchasedFalse(UUID userId, UUID ingredientId);

    Optional<GroceryItem> findFirstByUserIdAndIngredientIdIsNullAndItemNameIgnoreCaseAndIsPurchasedFalse(
            UUID userId,
            String itemName
    );

    void deleteByUserIdAndIsPurchasedTrue(UUID userId);
}
