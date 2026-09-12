package com.matra.inventory;

import com.matra.catalog.StorageLocation;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record AddInventoryBatchRequest(
        @NotNull(message = "ingredientId is required")
        UUID ingredientId,

        @NotNull(message = "grams is required")
        @DecimalMin(value = "0.01", message = "grams must be at least 0.01")
        BigDecimal grams,

        StorageLocation storageLocation,
        LocalDate purchaseDate,
        LocalDate expectedExpiryDate
) {
}
