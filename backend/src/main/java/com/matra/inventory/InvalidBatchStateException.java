package com.matra.inventory;

import java.util.UUID;

public class InvalidBatchStateException extends RuntimeException {
    public InvalidBatchStateException(UUID batchId, BatchStatus currentStatus) {
        super("Inventory batch " + batchId + " cannot be modified in status: " + currentStatus);
    }
}
