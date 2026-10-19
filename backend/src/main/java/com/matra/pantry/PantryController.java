package com.matra.pantry;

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
@RequestMapping("/api/pantry/items")
public class PantryController {

    private final PantryService pantryService;

    public PantryController(PantryService pantryService) {
        this.pantryService = pantryService;
    }

    @GetMapping
    public ResponseEntity<List<PantryItemDto>> listItems(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(pantryService.getItems(user.id()));
    }

    @PostMapping
    public ResponseEntity<PantryItemDto> addItem(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody AddPantryItemRequest request
    ) {
        PantryItemDto created = pantryService.addItem(user.id(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }
}
