package com.matra.catalog;

import com.matra.dashboard.MacroBreakdown;
import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.UUID;

public record IngredientCatalogItem(
        UUID id,
        String canonicalName,
        MacroBreakdown per100gMacros,
        StorageState storageState,
        StorageLocation defaultStorageLocation,
        int defaultShelfLifeDays,
        BigDecimal dryToCookedFactor,
        boolean isHighProteinPerishable,
        DietaryPreference dietaryTag,
        List<DietaryPreference> dietaryTags
) {
    public static IngredientCatalogItem from(IngredientCatalog entity) {
        MacroBreakdown macros = new MacroBreakdown(
                entity.getCaloriesPer100g().setScale(0, RoundingMode.HALF_UP).intValue(),
                entity.getProteinPer100g(),
                entity.getCarbsPer100g(),
                entity.getFatsPer100g()
        );

        List<DietaryPreference> compatibleTags = switch (entity.getDietaryTag()) {
            case VEGAN -> List.of(DietaryPreference.VEG, DietaryPreference.VEGAN);
            case VEG -> List.of(DietaryPreference.VEG);
            case NON_VEG -> List.of(DietaryPreference.NON_VEG);
        };

        return new IngredientCatalogItem(
                entity.getId(),
                entity.getCanonicalName(),
                macros,
                entity.getStorageState(),
                entity.getDefaultStorageLocation(),
                entity.getDefaultShelfLifeDays(),
                entity.getDryToCookedFactor(),
                entity.isHighProteinPerishable(),
                entity.getDietaryTag(),
                compatibleTags
        );
    }
}
