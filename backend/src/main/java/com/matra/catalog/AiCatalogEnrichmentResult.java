package com.matra.catalog;

public record AiCatalogEnrichmentResult(
        boolean isValidFoodOrPantryItem,
        String displayName,
        String normalizedName,
        ItemCategory category,
        MeasurementUnit defaultUnit,
        Integer avgShelfLifeDays
) {
}
