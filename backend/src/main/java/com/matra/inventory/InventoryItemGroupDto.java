package com.matra.inventory;

import com.matra.catalog.StorageLocation;
import com.matra.catalog.StorageState;
import com.matra.profile.DietaryPreference;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

public record InventoryItemGroupDto(
        UUID ingredientId,
        String canonicalName,
        StorageState storageState,
        StorageLocation storageLocation,
        boolean isHighProteinPerishable,
        BigDecimal dryToCookedFactor,
        DietaryPreference dietaryTag,
        BigDecimal totalRemainingGrams,
        LocalDate earliestExpiryDate,
        long earliestDaysUntilExpiry,
        List<InventoryBatchDto> batches
) {
}
