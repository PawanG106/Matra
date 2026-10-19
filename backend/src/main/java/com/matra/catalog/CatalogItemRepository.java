package com.matra.catalog;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface CatalogItemRepository extends JpaRepository<CatalogItem, Long> {

    Optional<CatalogItem> findByNormalizedName(String normalizedName);

    List<CatalogItem> findTop10ByOrderByDisplayNameAsc();

    @Query(value = """
            SELECT *
            FROM catalog_items
            WHERE LOWER(display_name) LIKE LOWER(:containsPattern)
               OR LOWER(normalized_name) LIKE LOWER(:containsPattern)
            ORDER BY
              CASE
                WHEN LOWER(normalized_name) = LOWER(:query) OR LOWER(display_name) = LOWER(:query) THEN 0
                WHEN LOWER(normalized_name) LIKE LOWER(:prefixPattern) OR LOWER(display_name) LIKE LOWER(:prefixPattern) THEN 1
                ELSE 2
              END,
              display_name ASC
            LIMIT 10
            """, nativeQuery = true)
    List<CatalogItem> searchFuzzy(
            @Param("query") String query,
            @Param("prefixPattern") String prefixPattern,
            @Param("containsPattern") String containsPattern
    );
}
