package com.matra.meals;

import com.matra.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/meals")
public class MealConfirmController {

    private final MealConfirmService mealConfirmService;

    public MealConfirmController(MealConfirmService mealConfirmService) {
        this.mealConfirmService = mealConfirmService;
    }

    @PostMapping("/confirm")
    public ResponseEntity<MealLogDto> confirmMeal(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestHeader(value = "Idempotency-Key", required = false) String idempotencyKey,
            @Valid @RequestBody ConfirmMealRequest request
    ) {
        return ResponseEntity.ok(mealConfirmService.confirmMeal(user.id(), request, idempotencyKey));
    }
}
