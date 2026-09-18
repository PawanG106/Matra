package com.matra.inventory;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record UpdateBatchGramsRequest(
        @NotNull(message = "remainingGrams is required")
        @DecimalMin(value = "0.00", message = "remainingGrams must be at least 0.00")
        BigDecimal remainingGrams
) {
}
