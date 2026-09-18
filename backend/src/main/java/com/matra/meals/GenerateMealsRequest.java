package com.matra.meals;

import jakarta.validation.constraints.NotNull;

public record GenerateMealsRequest(
        @NotNull(message = "mealSlot is required")
        MealSlot mealSlot,
        Boolean prioritizeExpiring
) {
    public boolean isPrioritizeExpiring() {
        return prioritizeExpiring == null || prioritizeExpiring;
    }
}
