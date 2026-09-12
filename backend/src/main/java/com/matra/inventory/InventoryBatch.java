package com.matra.inventory;

import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.StorageLocation;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

@Entity
@Table(name = "inventory_batches")
public class InventoryBatch {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ingredient_id", nullable = false)
    private IngredientCatalog ingredient;

    @Enumerated(EnumType.STRING)
    @Column(name = "storage_location", nullable = false, length = 16)
    private StorageLocation storageLocation;

    @Column(name = "initial_grams", nullable = false, precision = 8, scale = 2)
    private BigDecimal initialGrams;

    @Column(name = "remaining_grams", nullable = false, precision = 8, scale = 2)
    private BigDecimal remainingGrams;

    @Column(name = "purchase_date", nullable = false)
    private LocalDate purchaseDate;

    @Column(name = "expected_expiry_date", nullable = false)
    private LocalDate expectedExpiryDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private BatchStatus status;

    @Version
    @Column(name = "version", nullable = false)
    private Long version;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected InventoryBatch() {
    }

    public InventoryBatch(
            UUID userId,
            IngredientCatalog ingredient,
            StorageLocation storageLocation,
            BigDecimal initialGrams,
            BigDecimal remainingGrams,
            LocalDate purchaseDate,
            LocalDate expectedExpiryDate,
            BatchStatus status
    ) {
        this.userId = userId;
        this.ingredient = ingredient;
        this.storageLocation = storageLocation;
        this.initialGrams = initialGrams;
        this.remainingGrams = remainingGrams;
        this.purchaseDate = purchaseDate;
        this.expectedExpiryDate = expectedExpiryDate;
        this.status = status;
    }

    @PrePersist
    @PreUpdate
    void touchUpdatedAt() {
        this.updatedAt = Instant.now();
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public IngredientCatalog getIngredient() {
        return ingredient;
    }

    public StorageLocation getStorageLocation() {
        return storageLocation;
    }

    public BigDecimal getInitialGrams() {
        return initialGrams;
    }

    public BigDecimal getRemainingGrams() {
        return remainingGrams;
    }

    public void setRemainingGrams(BigDecimal remainingGrams) {
        this.remainingGrams = remainingGrams;
    }

    public LocalDate getPurchaseDate() {
        return purchaseDate;
    }

    public LocalDate getExpectedExpiryDate() {
        return expectedExpiryDate;
    }

    public BatchStatus getStatus() {
        return status;
    }

    public void setStatus(BatchStatus status) {
        this.status = status;
    }

    public Long getVersion() {
        return version;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
