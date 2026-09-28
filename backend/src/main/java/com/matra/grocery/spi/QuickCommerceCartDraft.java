package com.matra.grocery.spi;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record QuickCommerceCartDraft(
        UUID userId,
        QuickCommercePlatform platform,
        List<CartLineItem> items
) {
    public record CartLineItem(
            UUID ingredientId,
            String itemName,
            BigDecimal suggestedGrams
    ) {
    }
}
