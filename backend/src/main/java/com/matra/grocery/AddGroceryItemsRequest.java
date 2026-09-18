package com.matra.grocery;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record AddGroceryItemsRequest(
        @NotEmpty(message = "At least one grocery item is required")
        List<@Valid GroceryItemInput> items
) {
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
