package com.matra.grocery;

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

import java.util.List;

@RestController
@RequestMapping("/api/v1/grocery")
public class GroceryController {

    private final GroceryService groceryService;

    public GroceryController(GroceryService groceryService) {
        this.groceryService = groceryService;
    }

    @GetMapping
    public ResponseEntity<List<GroceryItemDto>> listGroceryItems(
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
}
