package com.matra.meals;

import com.fasterxml.jackson.annotation.JsonCreator;

import java.util.Locale;

public enum MealSlot {
    BREAKFAST,
    LUNCH,
    DINNER,
    POST_WORKOUT;

    @JsonCreator
    public static MealSlot fromValue(String value) {
        if (value == null) {
            return null;
        }
        String normalized = value.trim()
                .toUpperCase(Locale.ROOT)
                .replace('-', '_')
                .replace(' ', '_');
        return MealSlot.valueOf(normalized);
    }
}
