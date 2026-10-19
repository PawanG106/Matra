package com.matra.pantry;

import com.matra.catalog.CatalogItem;
import com.matra.catalog.ItemCategory;
import com.matra.catalog.MeasurementUnit;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;

public record PantryItemDto(
        Long id,
        Long catalogItemId,
        String displayName,
        String normalizedName,
        ItemCategory category,
        BigDecimal quantity,
        MeasurementUnit unit,
        LocalDate expiryDate,
        boolean aiEnriched,
        Instant createdAt
) {
    public static PantryItemDto from(PantryItem item) {
        CatalogItem catalog = item.getCatalogItem();
        return new PantryItemDto(
                item.getId(),
                catalog.getId(),
                catalog.getDisplayName(),
                catalog.getNormalizedName(),
                catalog.getCategory(),
                item.getQuantity(),
                item.getUnit(),
                item.getExpiryDate(),
                catalog.isAiEnriched(),
                item.getCreatedAt()
        );
    }
}
