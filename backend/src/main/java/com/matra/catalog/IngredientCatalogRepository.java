package com.matra.catalog;

import com.matra.profile.DietaryPreference;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface IngredientCatalogRepository extends JpaRepository<IngredientCatalog, UUID> {

    Optional<IngredientCatalog> findFirstByCanonicalNameIgnoreCaseAndDietaryTagIn(
            String canonicalName,
            Collection<DietaryPreference> dietaryTags
    );

    Optional<IngredientCatalog> findFirstByCanonicalNameIgnoreCase(String canonicalName);

    List<IngredientCatalog> findByCanonicalNameInAndDietaryTagIn(
            Collection<String> canonicalNames,
            Collection<DietaryPreference> dietaryTags
    );

    @Query(value = """
            SELECT *
            FROM ingredient_catalog
            WHERE dietary_tag IN (:allowedTags)
            ORDER BY canonical_name ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<IngredientCatalog> findAllByDietaryTags(
            @Param("allowedTags") Collection<String> allowedTags,
            @Param("limit") int limit
    );

    @Query(value = """
            SELECT *
            FROM ingredient_catalog
            WHERE dietary_tag IN (:allowedTags)
              AND embedding IS NOT NULL
            ORDER BY embedding <=> CAST(:vectorLiteral AS vector) ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<IngredientCatalog> searchByVector(
            @Param("vectorLiteral") String vectorLiteral,
            @Param("allowedTags") Collection<String> allowedTags,
            @Param("limit") int limit
    );

    @Query(value = """
            SELECT *
            FROM ingredient_catalog
            WHERE dietary_tag IN (:allowedTags)
              AND canonical_name ILIKE :containsPattern
            ORDER BY
              CASE
                WHEN LOWER(canonical_name) = LOWER(:query) THEN 0
                WHEN canonical_name ILIKE :prefixPattern THEN 1
                ELSE 2
              END,
              canonical_name ASC
            LIMIT :limit
            """, nativeQuery = true)
    List<IngredientCatalog> searchByText(
            @Param("query") String query,
            @Param("prefixPattern") String prefixPattern,
            @Param("containsPattern") String containsPattern,
            @Param("allowedTags") Collection<String> allowedTags,
            @Param("limit") int limit
    );
}
