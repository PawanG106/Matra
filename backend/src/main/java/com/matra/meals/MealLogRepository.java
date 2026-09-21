package com.matra.meals;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MealLogRepository extends JpaRepository<MealLog, UUID> {

    @EntityGraph(attributePaths = "items")
    Optional<MealLog> findByUserIdAndIdempotencyKey(UUID userId, String idempotencyKey);

    @EntityGraph(attributePaths = "items")
    List<MealLog> findByUserIdOrderByCookedAtDesc(UUID userId);

    @EntityGraph(attributePaths = "items")
    @Query("SELECT m FROM MealLog m WHERE m.id = :id")
    Optional<MealLog> findByIdWithItems(@Param("id") UUID id);
}
