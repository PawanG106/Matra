package com.matra.meals;

import jakarta.validation.constraints.NotNull;

import java.util.UUID;

public record ConfirmMealRequest(
        @NotNull(message = "sessionId is required")
        UUID sessionId,
        @NotNull(message = "selectedOptionIndex is required")
        Integer selectedOptionIndex,
        boolean includeRescueSideDish,
        String idempotencyKey
) {
}
