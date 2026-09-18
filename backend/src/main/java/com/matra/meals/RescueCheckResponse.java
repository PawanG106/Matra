package com.matra.meals;

import java.math.BigDecimal;
import java.util.UUID;

public record RescueCheckResponse(
        UUID sessionId,
        int selectedOptionIndex,
        boolean rescueTriggered,
        String leftoverIngredientName,
        BigDecimal leftoverGrams,
        RescueSideDishDto sideDish
) {
}
