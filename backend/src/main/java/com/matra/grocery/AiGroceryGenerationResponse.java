package com.matra.grocery;

import java.math.BigDecimal;
import java.util.List;

/**
 * Structured LLM output for AI-generated weekly grocery restock suggestions.
 */
public record AiGroceryGenerationResponse(
        List<AiGroceryItem> items
) {
    public record AiGroceryItem(
            String itemName,
            BigDecimal suggestedGrams,
            String reason
    ) {
    }
}
