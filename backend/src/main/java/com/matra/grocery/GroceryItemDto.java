package com.matra.grocery;

import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record GroceryItemDto(
        UUID id,
        UUID ingredientId,
        String itemName,
        BigDecimal suggestedGrams,
        GrocerySource source,
        DietaryPreference dietaryTag,
        boolean isPurchased,
        Instant createdAt
) {
    public static GroceryItemDto from(GroceryItem item) {
        return new GroceryItemDto(
                item.getId(),
                item.getIngredientId(),
                item.getItemName(),
                item.getSuggestedGrams(),
                item.getSource(),
                item.getDietaryTag(),
                item.isPurchased(),
                item.getCreatedAt()
        );
    }
}
