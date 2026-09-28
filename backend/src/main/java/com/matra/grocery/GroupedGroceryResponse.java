package com.matra.grocery;

import com.matra.grocery.spi.QuickCommercePlatform;

import java.util.List;

public record GroupedGroceryResponse(
        List<GroceryItemDto> depleted,
        List<GroceryItemDto> discarded,
        List<GroceryItemDto> macroGapSuggestion,
        List<GroceryItemDto> manualBasic,
        int totalCount,
        int purchasedCount,
        List<QuickCommercePlatform> v2Platforms,
        Integer remainingGenerations
) {
}
