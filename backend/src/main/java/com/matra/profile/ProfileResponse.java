package com.matra.profile;

import java.math.BigDecimal;
import java.time.Instant;

public record ProfileResponse(
        boolean profileCompleted,
        BigDecimal currentWeightKg,
        BigDecimal heightCm,
        Integer age,
        Gender gender,
        ActivityLevel activityLevel,
        BigDecimal targetWeightKg,
        Integer targetWeeks,
        DietaryPreference dietaryPreference,
        Integer dailyCalories,
        BigDecimal dailyProteinG,
        BigDecimal dailyCarbsG,
        BigDecimal dailyFatsG,
        String rateWarning,
        Instant updatedAt
) {
    public static ProfileResponse incomplete() {
        return new ProfileResponse(
                false,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null,
                null
        );
    }

    public static ProfileResponse from(UserProfile profile, String rateWarning) {
        return new ProfileResponse(
                true,
                profile.getCurrentWeightKg(),
                profile.getHeightCm(),
                profile.getAge(),
                profile.getGender(),
                profile.getActivityLevel(),
                profile.getTargetWeightKg(),
                profile.getTargetWeeks(),
                profile.getDietaryPreference(),
                profile.getDailyCalories(),
                profile.getDailyProteinG(),
                profile.getDailyCarbsG(),
                profile.getDailyFatsG(),
                rateWarning,
                profile.getUpdatedAt()
        );
    }
}
