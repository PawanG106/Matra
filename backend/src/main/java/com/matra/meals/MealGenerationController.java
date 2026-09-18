package com.matra.meals;

import com.matra.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/meals")
public class MealGenerationController {

    private final MealGenerationService mealGenerationService;
    private final LeftoverRescueService leftoverRescueService;

    public MealGenerationController(
            MealGenerationService mealGenerationService,
            LeftoverRescueService leftoverRescueService
    ) {
        this.mealGenerationService = mealGenerationService;
        this.leftoverRescueService = leftoverRescueService;
    }

    @PostMapping("/generate")
    public ResponseEntity<MealGenerationResponse> generateMeals(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody GenerateMealsRequest request
    ) {
        return ResponseEntity.ok(mealGenerationService.generateMeals(user.id(), request));
    }

    @PostMapping("/{sessionId}/rescue-check")
    public ResponseEntity<RescueCheckResponse> rescueCheck(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID sessionId,
            @Valid @RequestBody RescueCheckRequest request
    ) {
        return ResponseEntity.ok(leftoverRescueService.checkAndRescue(user.id(), sessionId, request));
    }
}
