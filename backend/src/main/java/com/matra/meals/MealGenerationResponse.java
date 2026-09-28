package com.matra.meals;

import com.matra.dashboard.MacroBreakdown;
import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record MealGenerationResponse(
        UUID sessionId,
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
    /**
     * Backward-compatible constructor for newly generated sessions without selection or rescue state.
     */
    public MealGenerationResponse(
            UUID sessionId,
            MealSlot mealSlot,
            boolean prioritizeExpiring,
            DietaryPreference dietaryPreference,
            MacroBreakdown remainingBudget,
            List<MealOptionDto> options,
            BigDecimal shortfallProteinG,
            int shortfallCalories,
            List<ProteinStapleSuggestion> recommendedProteinStaples
    ) {
        this(
                sessionId,
                mealSlot,
                prioritizeExpiring,
                dietaryPreference,
                remainingBudget,
                options,
                shortfallProteinG,
                shortfallCalories,
                recommendedProteinStaples,
                null,
                null
        );
    }

    /**
     * Hydrates a response DTO from a cached {@link MealSessionPayload}.
     */
    public static MealGenerationResponse fromSession(MealSessionPayload payload) {
        return new MealGenerationResponse(
                payload.sessionId(),
                payload.mealSlot(),
                payload.prioritizeExpiring(),
                payload.dietaryPreference(),
                payload.remainingBudget(),
                payload.options(),
                payload.shortfallProteinG(),
                payload.shortfallCalories(),
                payload.recommendedProteinStaples(),
                payload.selectedOptionIndex(),
                payload.rescueSideDish()
        );
    }
}
