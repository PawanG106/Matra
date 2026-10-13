package com.matra.grocery;

import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.StorageLocation;
import com.matra.inventory.InventoryBatch;
import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

public record GroceryItemDto(
        UUID id,
        UUID ingredientId,
        String itemName,
        BigDecimal suggestedGrams,
        GrocerySource source,
        DietaryPreference dietaryTag,
        boolean isPurchased,
        Instant createdAt,
        boolean stockedToInventory,
        StorageLocation stockedLocation,
        Integer stockedGrams,
        LocalDate expectedExpiryDate,
        StorageLocation defaultStorageLocation
) {
    public static GroceryItemDto from(GroceryItem item) {
        return from(item, null, null);
    }

    public static GroceryItemDto from(
            GroceryItem item,
            InventoryBatch stockedBatch,
            IngredientCatalog ingredient
    ) {
        boolean stockedToInventory = stockedBatch != null;
        StorageLocation stockedLocation = stockedBatch != null ? stockedBatch.getStorageLocation() : null;
        Integer stockedGrams = stockedBatch != null && stockedBatch.getInitialGrams() != null
                ? stockedBatch.getInitialGrams().setScale(0, RoundingMode.HALF_UP).intValue()
                : null;
        LocalDate expectedExpiryDate = stockedBatch != null ? stockedBatch.getExpectedExpiryDate() : null;
        StorageLocation defaultStorageLocation = ingredient != null ? ingredient.getDefaultStorageLocation() : null;

        return new GroceryItemDto(
                item.getId(),
                item.getIngredientId(),
                item.getItemName(),
                item.getSuggestedGrams(),
                item.getSource(),
                item.getDietaryTag(),
                item.isPurchased(),
                item.getCreatedAt(),
                stockedToInventory,
                stockedLocation,
                stockedGrams,
                expectedExpiryDate,
                defaultStorageLocation
        );
    }
}
