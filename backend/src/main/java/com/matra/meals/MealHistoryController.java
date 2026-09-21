package com.matra.meals;

import com.matra.auth.AuthenticatedUser;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/meals/history")
public class MealHistoryController {

    private final MealHistoryService mealHistoryService;

    public MealHistoryController(MealHistoryService mealHistoryService) {
        this.mealHistoryService = mealHistoryService;
    }

    @GetMapping
    public ResponseEntity<List<MealHistoryItemDto>> getHistory(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(mealHistoryService.getHistory(user.id()));
    }

    @PostMapping("/{mealLogId}/prepare")
    public ResponseEntity<MealGenerationResponse> prepareCookAgain(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID mealLogId
    ) {
        return ResponseEntity.ok(mealHistoryService.prepareCookAgain(user.id(), mealLogId));
    }
}
