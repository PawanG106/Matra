package com.matra.meals;

import java.math.BigDecimal;
import java.util.UUID;

public record MissingIngredientDto(
        UUID ingredientId,
        String ingredientName,
        BigDecimal requiredGrams,
        BigDecimal availableGrams,
        BigDecimal deficitGrams
) {
}
