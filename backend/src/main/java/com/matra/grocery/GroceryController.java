package com.matra.grocery;

import com.matra.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/grocery")
public class GroceryController {

    private final GroceryService groceryService;

    public GroceryController(GroceryService groceryService) {
        this.groceryService = groceryService;
    }

    @GetMapping
    public ResponseEntity<GroupedGroceryResponse> listGroceryItems(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(groceryService.listGroceryItems(user.id()));
    }

    @PostMapping
    public ResponseEntity<List<GroceryItemDto>> addGroceryItems(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody AddGroceryItemsRequest request
    ) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(groceryService.addGroceryItems(user.id(), request));
    }

    @PostMapping("/generate-ai")
    public ResponseEntity<GroupedGroceryResponse> generateAiGroceryList(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        return ResponseEntity.ok(groceryService.generateAiGroceryList(user.id()));
    }

    @PatchMapping("/{id}/toggle")
    public ResponseEntity<GroceryItemDto> togglePurchased(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("id") UUID id
    ) {
        return ResponseEntity.ok(groceryService.togglePurchased(user.id(), id));
    }

    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deleteGroceryItem(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable("id") UUID id
    ) {
        groceryService.deleteGroceryItem(user.id(), id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/purchased")
    public ResponseEntity<Void> clearPurchased(
            @AuthenticationPrincipal AuthenticatedUser user
    ) {
        groceryService.clearPurchased(user.id());
        return ResponseEntity.noContent().build();
    }
}
