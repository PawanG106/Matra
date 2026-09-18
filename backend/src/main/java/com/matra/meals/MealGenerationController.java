package com.matra.meals;

import com.matra.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/meals")
public class MealGenerationController {

    private final MealGenerationService mealGenerationService;

    public MealGenerationController(MealGenerationService mealGenerationService) {
        this.mealGenerationService = mealGenerationService;
    }

    @PostMapping("/generate")
    public ResponseEntity<MealGenerationResponse> generateMeals(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody GenerateMealsRequest request
    ) {
        return ResponseEntity.ok(mealGenerationService.generateMeals(user.id(), request));
    }
}
