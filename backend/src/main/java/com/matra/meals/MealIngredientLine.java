package com.matra.meals;

import java.math.BigDecimal;
import java.util.UUID;

public record MealIngredientLine(
        UUID ingredientId,
        String name,
        BigDecimal storedGramsToDeduct,
        BigDecimal displayGramsToWeigh,
        String weighingMode
) {
}
