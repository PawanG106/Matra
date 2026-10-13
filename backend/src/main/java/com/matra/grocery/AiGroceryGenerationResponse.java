package com.matra.grocery;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

/**
 * Structured LLM output for AI-generated weekly grocery restock suggestions.
 */
public record AiGroceryGenerationResponse(
        List<AiGroceryItem> items
) {
    public record AiGroceryItem(
            UUID ingredientId,
            String itemName,
            BigDecimal suggestedGrams,
            String reason
    ) {
        public AiGroceryItem(String itemName, BigDecimal suggestedGrams, String reason) {
            this(null, itemName, suggestedGrams, reason);
        }
    }
}
