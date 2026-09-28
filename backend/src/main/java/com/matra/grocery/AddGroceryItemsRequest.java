package com.matra.grocery;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AddGroceryItemsRequest(
        List<@Valid GroceryItemInput> items,
        UUID ingredientId,
        String itemName,
        @DecimalMin(value = "0.01", message = "suggestedGrams must be positive")
        BigDecimal suggestedGrams,
        GrocerySource source
) {
    public AddGroceryItemsRequest(List<GroceryItemInput> items) {
        this(items, null, null, null, null);
    }

    @AssertTrue(message = "Provide a non-empty items list or an itemName for single-item creation")
    public boolean isHasItemsOrSingleItem() {
        boolean hasBatch = items != null && !items.isEmpty();
        boolean hasSingle = (items == null || items.isEmpty()) && itemName != null && !itemName.isBlank();
        return hasBatch || hasSingle;
    }

    public List<GroceryItemInput> resolveItems() {
        if (items != null && !items.isEmpty()) {
            return items;
        }
        return List.of(new GroceryItemInput(ingredientId, itemName, suggestedGrams, source));
    }

    public record GroceryItemInput(
            UUID ingredientId,
            @NotBlank(message = "itemName is required")
            String itemName,
            @DecimalMin(value = "0.01", message = "suggestedGrams must be positive")
            BigDecimal suggestedGrams,
            GrocerySource source
    ) {
    }
}
