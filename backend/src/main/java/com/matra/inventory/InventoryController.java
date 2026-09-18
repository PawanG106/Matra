package com.matra.inventory;

import com.matra.auth.AuthenticatedUser;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/v1/inventory")
public class InventoryController {

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @GetMapping
    public ResponseEntity<InventoryResponse> getInventory(@AuthenticationPrincipal AuthenticatedUser user) {
        return ResponseEntity.ok(inventoryService.getInventory(user.id()));
    }

    @PostMapping("/batches")
    public ResponseEntity<InventoryBatchDto> addBatch(
            @AuthenticationPrincipal AuthenticatedUser user,
            @Valid @RequestBody AddInventoryBatchRequest request
    ) {
        InventoryBatchDto created = inventoryService.addBatch(user.id(), request);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    @PatchMapping("/batches/{batchId}")
    public ResponseEntity<InventoryBatchDto> updateBatchGrams(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID batchId,
            @Valid @RequestBody UpdateBatchGramsRequest request
    ) {
        return ResponseEntity.ok(inventoryService.updateBatchGrams(user.id(), batchId, request.remainingGrams()));
    }

    @PostMapping("/batches/{batchId}/discard")
    public ResponseEntity<InventoryBatchDto> discardBatch(
            @AuthenticationPrincipal AuthenticatedUser user,
            @PathVariable UUID batchId
    ) {
        return ResponseEntity.ok(inventoryService.discardBatch(user.id(), batchId));
    }
}
