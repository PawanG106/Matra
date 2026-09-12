package com.matra.inventory;

import com.matra.catalog.StorageLocation;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

public record InventoryBatchDto(
        UUID batchId,
        UUID ingredientId,
        String canonicalName,
        StorageLocation storageLocation,
        BigDecimal initialGrams,
        BigDecimal remainingGrams,
        LocalDate purchaseDate,
        LocalDate expectedExpiryDate,
        long daysUntilExpiry,
        int fifoPriorityOrder,
        BatchStatus status
) {
}
