package com.matra.grocery;

import java.util.UUID;

public class GroceryItemNotFoundException extends RuntimeException {
    public GroceryItemNotFoundException(UUID itemId) {
        super("Grocery item not found: " + itemId);
    }
}
