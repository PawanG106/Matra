package com.matra.catalog;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class CatalogService {

    private static final Logger log = LoggerFactory.getLogger(CatalogService.class);
    private static final int FALLBACK_SHELF_LIFE_DAYS = 14;

    private final CatalogItemRepository catalogItemRepository;
    private final AiCatalogEnrichmentClient aiCatalogEnrichmentClient;
    private final TransactionTemplate requiresNewTx;

    public CatalogService(
            CatalogItemRepository catalogItemRepository,
            AiCatalogEnrichmentClient aiCatalogEnrichmentClient,
            PlatformTransactionManager transactionManager
    ) {
        this.catalogItemRepository = catalogItemRepository;
        this.aiCatalogEnrichmentClient = aiCatalogEnrichmentClient;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    @Transactional(readOnly = true)
    public List<CatalogItemDto> search(String query) {
        List<CatalogItem> results;
        if (!StringUtils.hasText(query)) {
            results = catalogItemRepository.findTop10ByOrderByDisplayNameAsc();
        } else {
            String trimmed = query.trim();
            results = catalogItemRepository.searchFuzzy(trimmed, trimmed + "%", "%" + trimmed + "%");
        }
        return results.stream().map(CatalogItemDto::from).toList();
    }

    public CatalogItem getOrCreateCatalogItem(String rawInput) {
        if (!StringUtils.hasText(rawInput)) {
            throw new InvalidCatalogItemException("Item name must not be blank");
        }

        String normalizedInput = normalize(rawInput);

        // Step 1: Fast path — exact normalizedName lookup (0 AI calls)
        Optional<CatalogItem> fastHit = catalogItemRepository.findByNormalizedName(normalizedInput);
        if (fastHit.isPresent()) {
            return fastHit.get();
        }

        // Step 2: AI enrichment fallback on cache miss
        AiCatalogEnrichmentResult enrichment;
        try {
            enrichment = aiCatalogEnrichmentClient.enrich(rawInput.trim());
        } catch (RuntimeException ex) {
            log.warn("AI catalog enrichment failed for '{}', falling back to uncategorized item: {}",
                    rawInput, ex.getMessage());
            CatalogItem fallback = new CatalogItem(
                    toTitleCase(normalizedInput),
                    normalizedInput,
                    ItemCategory.OTHER,
                    MeasurementUnit.PIECES,
                    FALLBACK_SHELF_LIFE_DAYS,
                    false
            );
            return insertWithRaceProtection(fallback);
        }

        if (enrichment == null || !enrichment.isValidFoodOrPantryItem()) {
            throw new InvalidCatalogItemException("'" + rawInput.trim() + "' is not a valid food or pantry item");
        }

        // FR-3.2: Semantic deduplication using AI's canonical normalizedName
        String canonicalNormalized = StringUtils.hasText(enrichment.normalizedName())
                ? normalize(enrichment.normalizedName())
                : normalizedInput;

        Optional<CatalogItem> canonicalHit = catalogItemRepository.findByNormalizedName(canonicalNormalized);
        if (canonicalHit.isPresent()) {
            return canonicalHit.get();
        }

        String displayName = StringUtils.hasText(enrichment.displayName())
                ? enrichment.displayName().trim()
                : toTitleCase(canonicalNormalized);
        ItemCategory category = enrichment.category() != null ? enrichment.category() : ItemCategory.OTHER;
        MeasurementUnit defaultUnit = enrichment.defaultUnit() != null ? enrichment.defaultUnit() : MeasurementUnit.PIECES;
        Integer shelfLife = (enrichment.avgShelfLifeDays() != null && enrichment.avgShelfLifeDays() > 0)
                ? enrichment.avgShelfLifeDays()
                : FALLBACK_SHELF_LIFE_DAYS;

        CatalogItem toInsert = new CatalogItem(
                displayName,
                canonicalNormalized,
                category,
                defaultUnit,
                shelfLife,
                true
        );
        return insertWithRaceProtection(toInsert);
    }

    /**
     * Inserts in a REQUIRES_NEW transaction so a concurrent unique-constraint violation
     * does not mark any outer transaction rollback-only.
     */
    private CatalogItem insertWithRaceProtection(CatalogItem item) {
        try {
            return requiresNewTx.execute(status -> catalogItemRepository.saveAndFlush(item));
        } catch (DataIntegrityViolationException ex) {
            log.debug("Concurrent insert detected for '{}', re-fetching winning catalog record",
                    item.getNormalizedName());
            return catalogItemRepository.findByNormalizedName(item.getNormalizedName())
                    .orElseThrow(() -> ex);
        }
    }

    static String normalize(String input) {
        return input.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private static String toTitleCase(String normalized) {
        return Arrays.stream(normalized.split(" "))
                .filter(StringUtils::hasText)
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
    }
}
