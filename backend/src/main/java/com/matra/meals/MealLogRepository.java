package com.matra.meals;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface MealLogRepository extends JpaRepository<MealLog, UUID> {

    @EntityGraph(attributePaths = "items")
    Optional<MealLog> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);
}
