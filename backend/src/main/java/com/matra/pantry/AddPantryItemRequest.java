package com.matra.pantry;

import com.matra.catalog.MeasurementUnit;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AddPantryItemRequest(
        @NotBlank(message = "itemName is required")
        String itemName,

        @NotNull(message = "quantity is required")
        @DecimalMin(value = "0.01", message = "quantity must be at least 0.01")
        BigDecimal quantity,

        MeasurementUnit unit,
        LocalDate expiryDate
) {
}
