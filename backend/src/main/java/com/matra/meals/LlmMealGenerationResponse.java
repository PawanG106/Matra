package com.matra.meals;

import java.util.List;

public record LlmMealGenerationResponse(
        List<LlmMealOption> options
) {
}
