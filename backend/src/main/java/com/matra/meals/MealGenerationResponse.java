package com.matra.meals;

import com.matra.dashboard.MacroBreakdown;
import com.matra.profile.DietaryPreference;

import java.util.List;
import java.util.UUID;

public record MealGenerationResponse(
        UUID sessionId,
        MealSlot mealSlot,
        boolean prioritizeExpiring,
        DietaryPreference dietaryPreference,
        MacroBreakdown remainingBudget,
        List<MealOptionDto> options
) {
}
