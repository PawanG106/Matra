package com.matra.catalog;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AiEnrichIngredientRequest(
        @NotBlank(message = "Ingredient name is required")
        @Size(max = 160, message = "Ingredient name must be at most 160 characters")
        String name
) {
}
