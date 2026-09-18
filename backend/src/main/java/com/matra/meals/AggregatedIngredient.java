package com.matra.meals;

import com.matra.catalog.IngredientCatalog;

import java.math.BigDecimal;
import java.time.LocalDate;

public record AggregatedIngredient(
        IngredientCatalog ingredient,
        BigDecimal availableGrams,
        LocalDate earliestExpiryDate,
        boolean expiringWithin48h
) {
}
