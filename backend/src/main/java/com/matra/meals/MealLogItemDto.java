package com.matra.meals;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

public record MealLogItemDto(
        UUID id,
        UUID ingredientId,
        String ingredientName,
        BigDecimal gramsUsed,
        String weighingMode,
        boolean isRescueItem,
        List<BatchDeductionRecord> batchDeductions
) {
    public static MealLogItemDto from(MealLogItem item) {
        return new MealLogItemDto(
                item.getId(),
                item.getIngredientId(),
                item.getIngredientName(),
                item.getGramsUsed(),
                item.getWeighingMode(),
                item.isRescueItem(),
                List.copyOf(item.getBatchDeductions())
        );
    }
}
