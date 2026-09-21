package com.matra.meals;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Entity
@Table(name = "meal_log_items")
public class MealLogItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "meal_log_id", nullable = false)
    private MealLog mealLog;

    @Column(name = "ingredient_id")
    private UUID ingredientId;

    @Column(name = "ingredient_name", nullable = false, length = 160)
    private String ingredientName;

    @Column(name = "grams_used", nullable = false, precision = 8, scale = 2)
    private BigDecimal gramsUsed;

    @Column(name = "weighing_mode", nullable = false, length = 28)
    private String weighingMode;

    @Column(name = "is_rescue_item", nullable = false)
    private boolean isRescueItem;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "batch_deductions", nullable = false, columnDefinition = "jsonb")
    private List<BatchDeductionRecord> batchDeductions = new ArrayList<>();

    protected MealLogItem() {
    }

    public MealLogItem(
            UUID ingredientId,
            String ingredientName,
            BigDecimal gramsUsed,
            String weighingMode,
            boolean isRescueItem,
            List<BatchDeductionRecord> batchDeductions
    ) {
        this.ingredientId = ingredientId;
        this.ingredientName = ingredientName;
        this.gramsUsed = gramsUsed;
        this.weighingMode = weighingMode;
        this.isRescueItem = isRescueItem;
        this.batchDeductions = batchDeductions != null ? new ArrayList<>(batchDeductions) : new ArrayList<>();
    }

    public UUID getId() {
        return id;
    }

    public MealLog getMealLog() {
        return mealLog;
    }

    void setMealLog(MealLog mealLog) {
        this.mealLog = mealLog;
    }

    public UUID getIngredientId() {
        return ingredientId;
    }

    public String getIngredientName() {
        return ingredientName;
    }

    public BigDecimal getGramsUsed() {
        return gramsUsed;
    }

    public String getWeighingMode() {
        return weighingMode;
    }

    public boolean isRescueItem() {
        return isRescueItem;
    }

    public List<BatchDeductionRecord> getBatchDeductions() {
        return batchDeductions;
    }
}
