package com.matra.catalog;

import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;

public record AiEnrichedIngredientDto(
        String canonicalName,
        DietaryPreference dietaryTag,
        StorageLocation defaultStorageLocation,
        StorageState storageState,
        Integer defaultShelfLifeDays,
        Boolean isHighProteinPerishable,
        BigDecimal dryToCookedFactor,
        BigDecimal caloriesPer100g,
        BigDecimal proteinPer100g,
        BigDecimal carbsPer100g,
        BigDecimal fatsPer100g
) {
}
