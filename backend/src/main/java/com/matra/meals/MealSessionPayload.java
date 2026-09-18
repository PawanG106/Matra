package com.matra.meals;

import com.matra.dashboard.MacroBreakdown;
import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record MealSessionPayload(
        UUID sessionId,
        UUID userId,
        MealSlot mealSlot,
        boolean prioritizeExpiring,
        DietaryPreference dietaryPreference,
        MacroBreakdown remainingBudget,
        List<MealOptionDto> options,
        BigDecimal shortfallProteinG,
        int shortfallCalories,
        List<ProteinStapleSuggestion> recommendedProteinStaples,
        Integer selectedOptionIndex,
        RescueSideDishDto rescueSideDish
) {
    public MealSessionPayload withSelectionAndRescue(Integer selectedOptionIndex, RescueSideDishDto rescueSideDish) {
        return new MealSessionPayload(
                sessionId,
                userId,
                mealSlot,
                prioritizeExpiring,
                dietaryPreference,
                remainingBudget,
                options,
                shortfallProteinG,
                shortfallCalories,
                recommendedProteinStaples,
                selectedOptionIndex,
                rescueSideDish
        );
    }
}
