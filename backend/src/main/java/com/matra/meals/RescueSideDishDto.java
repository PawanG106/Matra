package com.matra.meals;

import com.matra.dashboard.MacroBreakdown;

import java.util.List;

public record RescueSideDishDto(
        String title,
        int prepTimeMinutes,
        MacroBreakdown macros,
        List<MealIngredientLine> ingredients,
        List<CookingFatStep> untrackedFats,
        List<String> cookingSteps
) {
}
