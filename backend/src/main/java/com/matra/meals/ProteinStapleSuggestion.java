package com.matra.meals;

import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;
import java.util.UUID;

public record ProteinStapleSuggestion(
        UUID ingredientId,
        String canonicalName,
        BigDecimal suggestedGrams,
        BigDecimal proteinPer100g,
        DietaryPreference dietaryTag
) {
}
