package com.matra.profile;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

import java.math.BigDecimal;

public record UpsertProfileRequest(
        @NotNull(message = "Current weight is required")
        @DecimalMin(value = "25.0", message = "Current weight must be at least 25 kg")
        @DecimalMax(value = "350.0", message = "Current weight must be at most 350 kg")
        BigDecimal currentWeightKg,

        @NotNull(message = "Height is required")
        @DecimalMin(value = "100.0", message = "Height must be at least 100 cm")
        @DecimalMax(value = "250.0", message = "Height must be at most 250 cm")
        BigDecimal heightCm,

        @NotNull(message = "Age is required")
        @Min(value = 13, message = "Age must be at least 13")
        @Max(value = 120, message = "Age must be at most 120")
        Integer age,

        @NotNull(message = "Gender is required")
        Gender gender,

        @NotNull(message = "Activity level is required")
        ActivityLevel activityLevel,

        @NotNull(message = "Target weight is required")
        @DecimalMin(value = "25.0", message = "Target weight must be at least 25 kg")
        @DecimalMax(value = "350.0", message = "Target weight must be at most 350 kg")
        BigDecimal targetWeightKg,

        @NotNull(message = "Target weeks is required")
        @Min(value = 1, message = "Target weeks must be at least 1")
        @Max(value = 260, message = "Target weeks must be at most 260")
        Integer targetWeeks,

        @NotNull(message = "Dietary preference is required")
        DietaryPreference dietaryPreference
) {
}
