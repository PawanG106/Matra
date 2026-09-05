package com.matra.weight;

import com.matra.profile.WeightLog;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record WeightEntryDto(
        UUID id,
        BigDecimal weightKg,
        Instant loggedAt
) {
    public static WeightEntryDto from(WeightLog log) {
        return new WeightEntryDto(log.getId(), log.getWeightKg(), log.getLoggedAt());
    }
}
