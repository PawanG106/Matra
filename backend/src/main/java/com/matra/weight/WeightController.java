package com.matra.weight;

import com.matra.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/weights")
public class WeightController {

    private final WeightService weightService;

    public WeightController(WeightService weightService) {
        this.weightService = weightService;
    }

    @GetMapping
    public ResponseEntity<WeightHistoryResponse> getHistory(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(weightService.getHistory(user.id()));
    }

    @PostMapping
    public ResponseEntity<LogWeightResponse> logWeight(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody LogWeightRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED).body(weightService.logWeight(user.id(), request));
    }
}
