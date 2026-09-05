package com.matra.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "user_profiles")
public class UserProfile {

    @Id
    @Column(name = "user_id", nullable = false)
    private UUID userId;

    @Column(name = "current_weight_kg", nullable = false, precision = 5, scale = 2)
    private BigDecimal currentWeightKg;

    @Column(name = "height_cm", nullable = false, precision = 5, scale = 2)
    private BigDecimal heightCm;

    @Column(name = "age", nullable = false)
    private Integer age;

    @Enumerated(EnumType.STRING)
    @Column(name = "gender", nullable = false, length = 16)
    private Gender gender;

    @Enumerated(EnumType.STRING)
    @Column(name = "activity_level", nullable = false, length = 24)
    private ActivityLevel activityLevel;

    @Column(name = "target_weight_kg", nullable = false, precision = 5, scale = 2)
    private BigDecimal targetWeightKg;

    @Column(name = "target_weeks", nullable = false)
    private Integer targetWeeks;

    @Enumerated(EnumType.STRING)
    @Column(name = "dietary_preference", nullable = false, length = 16)
    private DietaryPreference dietaryPreference;

    @Column(name = "daily_calories", nullable = false)
    private Integer dailyCalories;

    @Column(name = "daily_protein_g", nullable = false, precision = 6, scale = 2)
    private BigDecimal dailyProteinG;

    @Column(name = "daily_carbs_g", nullable = false, precision = 6, scale = 2)
    private BigDecimal dailyCarbsG;

    @Column(name = "daily_fats_g", nullable = false, precision = 6, scale = 2)
    private BigDecimal dailyFatsG;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected UserProfile() {
    }

    public UserProfile(UUID userId) {
        this.userId = userId;
    }

    @PrePersist
    @PreUpdate
    void onSave() {
        this.updatedAt = Instant.now();
    }

    public UUID getUserId() {
        return userId;
    }

    public BigDecimal getCurrentWeightKg() {
        return currentWeightKg;
    }

    public void setCurrentWeightKg(BigDecimal currentWeightKg) {
        this.currentWeightKg = currentWeightKg;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(BigDecimal heightCm) {
        this.heightCm = heightCm;
    }

    public Integer getAge() {
        return age;
    }

    public void setAge(Integer age) {
        this.age = age;
    }

    public Gender getGender() {
        return gender;
    }

    public void setGender(Gender gender) {
        this.gender = gender;
    }

    public ActivityLevel getActivityLevel() {
        return activityLevel;
    }

    public void setActivityLevel(ActivityLevel activityLevel) {
        this.activityLevel = activityLevel;
    }

    public BigDecimal getTargetWeightKg() {
        return targetWeightKg;
    }

    public void setTargetWeightKg(BigDecimal targetWeightKg) {
        this.targetWeightKg = targetWeightKg;
    }

    public Integer getTargetWeeks() {
        return targetWeeks;
    }

    public void setTargetWeeks(Integer targetWeeks) {
        this.targetWeeks = targetWeeks;
    }

    public DietaryPreference getDietaryPreference() {
        return dietaryPreference;
    }

    public void setDietaryPreference(DietaryPreference dietaryPreference) {
        this.dietaryPreference = dietaryPreference;
    }

    public Integer getDailyCalories() {
        return dailyCalories;
    }

    public void setDailyCalories(Integer dailyCalories) {
        this.dailyCalories = dailyCalories;
    }

    public BigDecimal getDailyProteinG() {
        return dailyProteinG;
    }

    public void setDailyProteinG(BigDecimal dailyProteinG) {
        this.dailyProteinG = dailyProteinG;
    }

    public BigDecimal getDailyCarbsG() {
        return dailyCarbsG;
    }

    public void setDailyCarbsG(BigDecimal dailyCarbsG) {
        this.dailyCarbsG = dailyCarbsG;
    }

    public BigDecimal getDailyFatsG() {
        return dailyFatsG;
    }

    public void setDailyFatsG(BigDecimal dailyFatsG) {
        this.dailyFatsG = dailyFatsG;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
