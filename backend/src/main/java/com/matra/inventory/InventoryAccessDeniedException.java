package com.matra.inventory;

import java.util.UUID;

public class InventoryAccessDeniedException extends RuntimeException {
    public InventoryAccessDeniedException(UUID batchId) {
        super("Access denied for inventory batch: " + batchId);
    }
}
