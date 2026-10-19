package com.matra.catalog;

import com.matra.profile.DietaryPreference;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * Canonical IFCT/USDA ingredient entry in {@code ingredient_catalog}.
 * Note: {@code embedding} (pgvector) is intentionally omitted from JPA mapping
 * so Hibernate {@code ddl-auto=validate} succeeds; vector queries run via native SQL.
 */
@Entity
@Table(name = "ingredient_catalog")
public class IngredientCatalog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "id", nullable = false)
    private UUID id;

    @Column(name = "canonical_name", nullable = false, unique = true, length = 160)
    private String canonicalName;

    @Enumerated(EnumType.STRING)
    @Column(name = "dietary_tag", nullable = false, length = 16)
    private DietaryPreference dietaryTag;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_storage_location", nullable = false, length = 16)
    private StorageLocation defaultStorageLocation;

    @Enumerated(EnumType.STRING)
    @Column(name = "storage_state", nullable = false, length = 16)
    private StorageState storageState;

    @Column(name = "default_shelf_life_days", nullable = false)
    private Integer defaultShelfLifeDays;

    @Column(name = "is_high_protein_perishable", nullable = false)
    private boolean highProteinPerishable;

    @Column(name = "dry_to_cooked_factor", nullable = false, precision = 5, scale = 2)
    private BigDecimal dryToCookedFactor;

    @Column(name = "calories_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal caloriesPer100g;

    @Column(name = "protein_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal proteinPer100g;

    @Column(name = "carbs_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal carbsPer100g;

    @Column(name = "fats_per_100g", nullable = false, precision = 6, scale = 2)
    private BigDecimal fatsPer100g;

    protected IngredientCatalog() {
    }

    public IngredientCatalog(
            String canonicalName,
            DietaryPreference dietaryTag,
            StorageLocation defaultStorageLocation,
            StorageState storageState,
            Integer defaultShelfLifeDays,
            boolean highProteinPerishable,
            BigDecimal dryToCookedFactor,
            BigDecimal caloriesPer100g,
            BigDecimal proteinPer100g,
            BigDecimal carbsPer100g,
            BigDecimal fatsPer100g
    ) {
        this.canonicalName = canonicalName;
        this.dietaryTag = dietaryTag;
        this.defaultStorageLocation = defaultStorageLocation;
        this.storageState = storageState;
        this.defaultShelfLifeDays = defaultShelfLifeDays;
        this.highProteinPerishable = highProteinPerishable;
        this.dryToCookedFactor = dryToCookedFactor;
        this.caloriesPer100g = caloriesPer100g;
        this.proteinPer100g = proteinPer100g;
        this.carbsPer100g = carbsPer100g;
        this.fatsPer100g = fatsPer100g;
    }

    public UUID getId() {
        return id;
    }

    public String getCanonicalName() {
        return canonicalName;
    }

    public DietaryPreference getDietaryTag() {
        return dietaryTag;
    }

    public StorageLocation getDefaultStorageLocation() {
        return defaultStorageLocation;
    }

    public StorageState getStorageState() {
        return storageState;
    }

    public Integer getDefaultShelfLifeDays() {
        return defaultShelfLifeDays;
    }

    public boolean isHighProteinPerishable() {
        return highProteinPerishable;
    }

    public BigDecimal getDryToCookedFactor() {
        return dryToCookedFactor;
    }

    public BigDecimal getCaloriesPer100g() {
        return caloriesPer100g;
    }

    public BigDecimal getProteinPer100g() {
        return proteinPer100g;
    }

    public BigDecimal getCarbsPer100g() {
        return carbsPer100g;
    }

    public BigDecimal getFatsPer100g() {
        return fatsPer100g;
    }
}
