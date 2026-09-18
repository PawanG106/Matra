package com.matra.meals;

import java.util.List;

public record LlmRescueSideDishResponse(
        String title,
        Integer prepTimeMinutes,
        List<MealIngredientLine> ingredients,
        List<CookingFatStep> untrackedFats,
        List<String> cookingSteps
) {
}
