package com.matra.grocery.spi;

public record QuickCommerceAvailability(
        QuickCommercePlatform platform,
        boolean available,
        int matchedItemsCount,
        int unavailableItemsCount,
        String message
) {
}
