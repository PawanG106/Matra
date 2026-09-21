package com.matra.meals;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MealHistoryItemDto(
        UUID id,
        MealSlot mealSlot,
        String title,
        String rescueSideTitle,
        Instant cookedAt,
        int totalCalories,
        BigDecimal totalProteinG,
        BigDecimal totalCarbsG,
        BigDecimal totalFatsG,
        List<String> cookingSteps,
        List<MealLogItemDto> items,
        boolean canCookAgain,
        List<MissingIngredientDto> missingIngredients
) {
}
