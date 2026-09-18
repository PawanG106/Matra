package com.matra.meals;

import com.matra.dashboard.MacroBreakdown;

import java.util.List;

public record MealOptionDto(
        int optionIndex,
        String title,
        int prepTimeMinutes,
        MacroBreakdown macros,
        List<MealIngredientLine> ingredients,
        List<CookingFatStep> untrackedFats,
        List<String> cookingSteps,
        boolean usesExpiringItems,
        List<String> expiringIngredientsUsed
) {
}
