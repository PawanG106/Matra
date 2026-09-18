package com.matra.inventory;

import com.matra.catalog.StorageLocation;

import java.util.List;
import java.util.Map;

public record InventoryResponse(
        Map<StorageLocation, List<InventoryItemGroupDto>> zones,
        Map<StorageLocation, Integer> counts,
        List<InventoryBatchDto> urgentExpiringBatches
) {
}
