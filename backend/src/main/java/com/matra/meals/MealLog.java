package com.matra.meals;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(
        name = "meal_logs",
        uniqueConstraints = @UniqueConstraint(columnNames = {"user_id", "idempotency_key"})
)
public class MealLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "idempotency_key", nullable = false, length = 64)
    private String idempotencyKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "meal_slot", nullable = false, length = 20)
    private MealSlot mealSlot;

    @Column(name = "title", nullable = false, length = 180)
    private String title;

    @Column(name = "rescue_side_title", length = 180)
    private String rescueSideTitle;

    @Column(name = "total_calories", nullable = false)
    private int totalCalories;

    @Column(name = "total_protein_g", nullable = false, precision = 6, scale = 2)
    private BigDecimal totalProteinG;

    @Column(name = "total_carbs_g", nullable = false, precision = 6, scale = 2)
    private BigDecimal totalCarbsG;

    @Column(name = "total_fats_g", nullable = false, precision = 6, scale = 2)
    private BigDecimal totalFatsG;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "cooking_steps_json", nullable = false, columnDefinition = "jsonb")
    private List<String> cookingStepsJson = new ArrayList<>();

    @Column(name = "cooked_at", nullable = false)
    private Instant cookedAt;

    @OneToMany(mappedBy = "mealLog", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("id ASC")
    private List<MealLogItem> items = new ArrayList<>();

    protected MealLog() {
    }

    public MealLog(
            UUID userId,
            String idempotencyKey,
            MealSlot mealSlot,
            String title,
            String rescueSideTitle,
            int totalCalories,
            BigDecimal totalProteinG,
            BigDecimal totalCarbsG,
            BigDecimal totalFatsG,
            List<String> cookingStepsJson
    ) {
        this.userId = userId;
        this.idempotencyKey = idempotencyKey;
        this.mealSlot = mealSlot;
        this.title = title;
        this.rescueSideTitle = rescueSideTitle;
        this.totalCalories = totalCalories;
        this.totalProteinG = totalProteinG;
        this.totalCarbsG = totalCarbsG;
        this.totalFatsG = totalFatsG;
        this.cookingStepsJson = cookingStepsJson != null ? new ArrayList<>(cookingStepsJson) : new ArrayList<>();
    }

    @PrePersist
    void onPrePersist() {
        if (this.cookedAt == null) {
            this.cookedAt = Instant.now();
        }
    }

    public void addItem(MealLogItem item) {
        item.setMealLog(this);
        this.items.add(item);
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public String getIdempotencyKey() {
        return idempotencyKey;
    }

    public MealSlot getMealSlot() {
        return mealSlot;
    }

    public String getTitle() {
        return title;
    }

    public String getRescueSideTitle() {
        return rescueSideTitle;
    }

    public int getTotalCalories() {
        return totalCalories;
    }

    public BigDecimal getTotalProteinG() {
        return totalProteinG;
    }

    public BigDecimal getTotalCarbsG() {
        return totalCarbsG;
    }

    public BigDecimal getTotalFatsG() {
        return totalFatsG;
    }

    public List<String> getCookingStepsJson() {
        return cookingStepsJson;
    }

    public Instant getCookedAt() {
        return cookedAt;
    }

    public List<MealLogItem> getItems() {
        return items;
    }
}
