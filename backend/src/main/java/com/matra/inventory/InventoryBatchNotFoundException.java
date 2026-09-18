package com.matra.inventory;

import java.util.UUID;

public class InventoryBatchNotFoundException extends RuntimeException {
    public InventoryBatchNotFoundException(UUID batchId) {
        super("Inventory batch not found: " + batchId);
    }
}
