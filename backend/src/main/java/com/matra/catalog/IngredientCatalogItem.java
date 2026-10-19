package com.matra.catalog;

import com.matra.dashboard.MacroBreakdown;
import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record IngredientCatalogItem(
        UUID id,
        String canonicalName,
        MacroBreakdown per100gMacros,
        StorageState storageState,
        StorageLocation defaultStorageLocation,
        int defaultShelfLifeDays,
        Map<StorageLocation, Integer> shelfLifeDaysByLocation,
        BigDecimal dryToCookedFactor,
        boolean isHighProteinPerishable,
        DietaryPreference dietaryTag,
        List<DietaryPreference> dietaryTags
) {
    public IngredientCatalogItem {
        if (shelfLifeDaysByLocation == null || shelfLifeDaysByLocation.isEmpty()) {
            shelfLifeDaysByLocation = computeShelfLifeDaysByLocation(defaultStorageLocation, defaultShelfLifeDays);
        } else {
            shelfLifeDaysByLocation = Collections.unmodifiableMap(new EnumMap<>(shelfLifeDaysByLocation));
        }
    }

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
                computeShelfLifeDaysByLocation(entity.getDefaultStorageLocation(), entity.getDefaultShelfLifeDays()),
                entity.getDryToCookedFactor(),
                entity.isHighProteinPerishable(),
                entity.getDietaryTag(),
                compatibleTags
        );
    }

    public static Map<StorageLocation, Integer> computeShelfLifeDaysByLocation(
            StorageLocation defaultStorageLocation,
            int defaultShelfLifeDays
    ) {
        StorageLocation effectiveDefault = defaultStorageLocation != null
                ? defaultStorageLocation
                : StorageLocation.PANTRY;
        EnumMap<StorageLocation, Integer> byLocation = new EnumMap<>(StorageLocation.class);
        byLocation.put(
                StorageLocation.FRIDGE,
                effectiveDefault == StorageLocation.FRIDGE
                        ? defaultShelfLifeDays
                        : (effectiveDefault == StorageLocation.FREEZER
                                ? 3
                                : Math.min(365, Math.max(7, defaultShelfLifeDays)))
        );
        byLocation.put(
                StorageLocation.FREEZER,
                effectiveDefault == StorageLocation.FREEZER
                        ? defaultShelfLifeDays
                        : Math.min(365, Math.max(90, defaultShelfLifeDays * 6))
        );
        byLocation.put(
                StorageLocation.PANTRY,
                effectiveDefault == StorageLocation.PANTRY
                        ? defaultShelfLifeDays
                        : Math.max(1, defaultShelfLifeDays / 3)
        );
        return Collections.unmodifiableMap(byLocation);
    }
}
