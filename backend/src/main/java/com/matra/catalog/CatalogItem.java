package com.matra.catalog;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import org.hibernate.annotations.CreationTimestamp;

import java.time.Instant;

/**
 * Shared self-populating pantry catalog entry persisted via read-through AI enrichment.
 */
@Entity
@Table(
        name = "catalog_items",
        indexes = {
                @Index(name = "idx_catalog_items_normalized_name", columnList = "normalized_name", unique = true)
        }
)
public class CatalogItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id", nullable = false)
    private Long id;

    @Column(name = "display_name", nullable = false, length = 160)
    private String displayName;

    @Column(name = "normalized_name", nullable = false, unique = true, length = 160)
    private String normalizedName;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 32)
    private ItemCategory category;

    @Enumerated(EnumType.STRING)
    @Column(name = "default_unit", nullable = false, length = 32)
    private MeasurementUnit defaultUnit;

    @Column(name = "avg_shelf_life_days")
    private Integer avgShelfLifeDays;

    @Column(name = "ai_enriched", nullable = false)
    private boolean aiEnriched = true;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected CatalogItem() {
    }

    public CatalogItem(
            String displayName,
            String normalizedName,
            ItemCategory category,
            MeasurementUnit defaultUnit,
            Integer avgShelfLifeDays,
            boolean aiEnriched
    ) {
        this.displayName = displayName;
        this.normalizedName = normalizedName;
        this.category = category;
        this.defaultUnit = defaultUnit;
        this.avgShelfLifeDays = avgShelfLifeDays;
        this.aiEnriched = aiEnriched;
    }

    public Long getId() {
        return id;
    }

    public String getDisplayName() {
        return displayName;
    }

    public String getNormalizedName() {
        return normalizedName;
    }

    public ItemCategory getCategory() {
        return category;
    }

    public MeasurementUnit getDefaultUnit() {
        return defaultUnit;
    }

    public Integer getAvgShelfLifeDays() {
        return avgShelfLifeDays;
    }

    public boolean isAiEnriched() {
        return aiEnriched;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
