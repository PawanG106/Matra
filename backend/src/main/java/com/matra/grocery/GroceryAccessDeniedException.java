package com.matra.grocery;

import java.util.UUID;

public class GroceryAccessDeniedException extends RuntimeException {
    public GroceryAccessDeniedException(UUID itemId) {
        super("Access denied for grocery item: " + itemId);
    }
}
