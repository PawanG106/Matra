package com.matra.grocery;

import com.matra.profile.DietaryPreference;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "grocery_items")
public class GroceryItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "ingredient_id")
    private UUID ingredientId;

    @Column(name = "item_name", nullable = false, length = 160)
    private String itemName;

    @Column(name = "suggested_grams", precision = 8, scale = 2)
    private BigDecimal suggestedGrams;

    @Enumerated(EnumType.STRING)
    @Column(name = "source", nullable = false, length = 28)
    private GrocerySource source;

    @Enumerated(EnumType.STRING)
    @Column(name = "dietary_tag", nullable = false, length = 16)
    private DietaryPreference dietaryTag;

    @Column(name = "is_purchased", nullable = false)
    private boolean isPurchased;

    @Column(name = "stocked_batch_id")
    private UUID stockedBatchId;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected GroceryItem() {
    }

    public GroceryItem(
            UUID userId,
            UUID ingredientId,
            String itemName,
            BigDecimal suggestedGrams,
            GrocerySource source,
            DietaryPreference dietaryTag,
            boolean isPurchased
    ) {
        this.userId = userId;
        this.ingredientId = ingredientId;
        this.itemName = itemName;
        this.suggestedGrams = suggestedGrams;
        this.source = source;
        this.dietaryTag = dietaryTag;
        this.isPurchased = isPurchased;
    }

    @PrePersist
    void onPrePersist() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public UUID getIngredientId() {
        return ingredientId;
    }

    public void setIngredientId(UUID ingredientId) {
        this.ingredientId = ingredientId;
    }

    public String getItemName() {
        return itemName;
    }

    public BigDecimal getSuggestedGrams() {
        return suggestedGrams;
    }

    public GrocerySource getSource() {
        return source;
    }

    public DietaryPreference getDietaryTag() {
        return dietaryTag;
    }

    public boolean isPurchased() {
        return isPurchased;
    }

    public void setPurchased(boolean purchased) {
        isPurchased = purchased;
    }

    public UUID getStockedBatchId() {
        return stockedBatchId;
    }

    public void setStockedBatchId(UUID stockedBatchId) {
        this.stockedBatchId = stockedBatchId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
