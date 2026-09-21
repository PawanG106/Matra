package com.matra.grocery;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface GroceryItemRepository extends JpaRepository<GroceryItem, UUID> {

    List<GroceryItem> findByUserIdOrderByCreatedAtDesc(UUID userId);

    boolean existsByUserIdAndIngredientIdAndIsPurchasedFalse(UUID userId, UUID ingredientId);
}
