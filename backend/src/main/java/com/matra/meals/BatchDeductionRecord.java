package com.matra.meals;

import java.math.BigDecimal;
import java.util.UUID;

public record BatchDeductionRecord(
        UUID batchId,
        BigDecimal deductedGrams
) {
}
