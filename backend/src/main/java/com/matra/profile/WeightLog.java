package com.matra.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "weight_logs")
public class WeightLog {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "weight_kg", nullable = false, precision = 5, scale = 2)
    private BigDecimal weightKg;

    @Column(name = "logged_at", nullable = false, updatable = false)
    private Instant loggedAt;

    protected WeightLog() {
    }

    public WeightLog(UUID userId, BigDecimal weightKg) {
        this.userId = userId;
        this.weightKg = weightKg;
    }

    @PrePersist
    void onCreate() {
        if (this.loggedAt == null) {
            this.loggedAt = Instant.now();
        }
    }

    public UUID getId() {
        return id;
    }

    public UUID getUserId() {
        return userId;
    }

    public BigDecimal getWeightKg() {
        return weightKg;
    }

    public Instant getLoggedAt() {
        return loggedAt;
    }
}
