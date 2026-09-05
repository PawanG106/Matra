package com.matra.weight;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record LogWeightRequest(
        @NotNull @DecimalMin("25.0") @DecimalMax("350.0") BigDecimal weightKg,
        boolean recalculateMacros
) {
}
