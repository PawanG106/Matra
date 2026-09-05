package com.matra.catalog;

import com.matra.auth.AuthenticatedUser;
import com.matra.profile.DietaryPreference;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/ingredients")
public class IngredientController {

    private final IngredientSearchService ingredientSearchService;

    public IngredientController(IngredientSearchService ingredientSearchService) {
        this.ingredientSearchService = ingredientSearchService;
    }

    @GetMapping("/search")
    public ResponseEntity<List<IngredientCatalogItem>> search(
            @AuthenticationPrincipal AuthenticatedUser user,
            @RequestParam(name = "q", required = false) String query,
            @RequestParam(name = "dietary", required = false) DietaryPreference dietary
    ) {
        return ResponseEntity.ok(ingredientSearchService.search(user.id(), query, dietary));
    }

    @GetMapping("/{id}")
    public ResponseEntity<IngredientCatalogItem> getById(@PathVariable UUID id) {
        return ResponseEntity.ok(ingredientSearchService.getById(id));
    }
}
