package com.matra.weight;

import com.matra.profile.ProfileResponse;

public record LogWeightResponse(
        WeightEntryDto entry,
        boolean recalculated,
        ProfileResponse updatedProfile
) {
}
