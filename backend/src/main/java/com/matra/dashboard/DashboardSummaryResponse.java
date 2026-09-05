package com.matra.dashboard;

public record DashboardSummaryResponse(
        String date,
        boolean profileCompleted,
        MacroBreakdown target,
        MacroBreakdown consumed,
        MacroBreakdown remaining,
        MacroBreakdown overflow,
        boolean isOverCalories
) {
}
