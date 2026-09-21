package com.matra.meals;

import com.matra.dashboard.DashboardSummaryResponse;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record MealLogDto(
        UUID id,
        MealSlot mealSlot,
        String title,
        String rescueSideTitle,
        int totalCalories,
        BigDecimal totalProteinG,
        BigDecimal totalCarbsG,
        BigDecimal totalFatsG,
        List<String> cookingSteps,
        Instant cookedAt,
        List<MealLogItemDto> items,
        DashboardSummaryResponse macroSummary
) {
    public static MealLogDto from(MealLog log, DashboardSummaryResponse macroSummary) {
        List<MealLogItemDto> itemDtos = log.getItems().stream()
                .map(MealLogItemDto::from)
                .toList();
        return new MealLogDto(
                log.getId(),
                log.getMealSlot(),
                log.getTitle(),
                log.getRescueSideTitle(),
                log.getTotalCalories(),
                log.getTotalProteinG(),
                log.getTotalCarbsG(),
                log.getTotalFatsG(),
                List.copyOf(log.getCookingStepsJson()),
                log.getCookedAt(),
                itemDtos,
                macroSummary
        );
    }
}
