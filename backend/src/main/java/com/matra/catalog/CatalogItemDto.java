package com.matra.catalog;

import java.time.Instant;

public record CatalogItemDto(
        Long id,
        String displayName,
        String normalizedName,
        ItemCategory category,
        MeasurementUnit defaultUnit,
        Integer avgShelfLifeDays,
        boolean aiEnriched,
        Instant createdAt
) {
    public static CatalogItemDto from(CatalogItem item) {
        return new CatalogItemDto(
                item.getId(),
                item.getDisplayName(),
                item.getNormalizedName(),
                item.getCategory(),
                item.getDefaultUnit(),
                item.getAvgShelfLifeDays(),
                item.isAiEnriched(),
                item.getCreatedAt()
        );
    }
}
