package com.matra.meals;

import java.math.BigDecimal;

public record CookingFatStep(
        String fatName,
        BigDecimal grams
) {
}
