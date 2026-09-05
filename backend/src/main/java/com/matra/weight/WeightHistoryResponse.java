package com.matra.weight;

import java.math.BigDecimal;
import java.util.List;

public record WeightHistoryResponse(
        BigDecimal startWeightKg,
        BigDecimal currentWeightKg,
        BigDecimal targetWeightKg,
        BigDecimal deltaKg,
        List<WeightEntryDto> entries
) {
}
