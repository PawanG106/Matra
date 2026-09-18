package com.matra.meals;

import jakarta.validation.constraints.NotNull;

public record RescueCheckRequest(
        @NotNull(message = "selectedOptionIndex is required")
        Integer selectedOptionIndex
) {
}
