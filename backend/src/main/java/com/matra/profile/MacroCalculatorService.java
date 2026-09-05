package com.matra.profile;

import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

@Service
public class MacroCalculatorService {

    private static final int MIN_CALORIES = 1200;
    private static final int MAX_CALORIES = 6000;
    private static final double KCAL_PER_KG = 7700.0;
    private static final double MIN_CARBS_G = 50.0;
    private static final double SAFE_MAX_WEEKLY_LOSS_KG = 1.0;
    private static final double SAFE_MAX_WEEKLY_GAIN_KG = 0.75;

    public MacroCalculationResult calculate(
            double currentWeightKg,
            double heightCm,
            int age,
            Gender gender,
            ActivityLevel activityLevel,
            double targetWeightKg,
            int targetWeeks
    ) {
        double genderOffset = switch (gender) {
            case MALE -> 5.0;
            case FEMALE -> -161.0;
            case OTHER -> -78.0;
        };

        double bmr = 10.0 * currentWeightKg + 6.25 * heightCm - 5.0 * age + genderOffset;
        double tdee = bmr * activityLevel.getMultiplier();
        double dailyAdjustment = (targetWeightKg - currentWeightKg) * KCAL_PER_KG / (targetWeeks * 7.0);
        int dailyCalories = Math.clamp(Math.round(tdee + dailyAdjustment), MIN_CALORIES, MAX_CALORIES);

        double maxProteinFromCalorieCap = (0.40 * dailyCalories) / 4.0;
        double rawProteinG = Math.min(1.8 * currentWeightKg, maxProteinFromCalorieCap);
        BigDecimal proteinG = roundToOneDecimal(rawProteinG);

        double rawFatsG = (0.25 * dailyCalories) / 9.0;
        BigDecimal fatsG = roundToOneDecimal(rawFatsG);

        double remainingCaloriesForCarbs = dailyCalories
                - proteinG.doubleValue() * 4.0
                - fatsG.doubleValue() * 9.0;
        double rawCarbsG = Math.max(MIN_CARBS_G, remainingCaloriesForCarbs / 4.0);
        BigDecimal carbsG = roundToOneDecimal(rawCarbsG);

        String rateWarning = computeRateWarning(currentWeightKg, targetWeightKg, targetWeeks);
        return new MacroCalculationResult(dailyCalories, proteinG, carbsG, fatsG, rateWarning);
    }

    public String computeRateWarning(double currentWeightKg, double targetWeightKg, int targetWeeks) {
        double weeklyChangeKg = (currentWeightKg - targetWeightKg) / targetWeeks;
        if (weeklyChangeKg > SAFE_MAX_WEEKLY_LOSS_KG) {
            return String.format(
                    Locale.US,
                    "Projected weekly weight loss (%.2f kg/wk) exceeds the safe 1.0 kg/week guideline.",
                    weeklyChangeKg
            );
        }
        if (weeklyChangeKg < -SAFE_MAX_WEEKLY_GAIN_KG) {
            return String.format(
                    Locale.US,
                    "Projected weekly weight gain (%.2f kg/wk) exceeds the safe 0.75 kg/week guideline.",
                    Math.abs(weeklyChangeKg)
            );
        }
        return null;
    }

    private BigDecimal roundToOneDecimal(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP);
    }

    public record MacroCalculationResult(
            int dailyCalories,
            BigDecimal dailyProteinG,
            BigDecimal dailyCarbsG,
            BigDecimal dailyFatsG,
            String rateWarning
    ) {
    }
}
