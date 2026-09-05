package com.matra.dashboard;

import java.math.BigDecimal;

public record MacroBreakdown(
        int calories,
        BigDecimal proteinG,
        BigDecimal carbsG,
        BigDecimal fatsG
) {
    public static MacroBreakdown zero() {
        return new MacroBreakdown(0, BigDecimal.ZERO, BigDecimal.ZERO, BigDecimal.ZERO);
    }
}
