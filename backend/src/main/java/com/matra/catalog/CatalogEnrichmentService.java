package com.matra.catalog;

import com.matra.ai.AiProviderException;
import com.matra.ai.AiProviderRouter;
import com.matra.profile.DietaryPreference;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * On-demand AI enrichment and deduplicated persistence for {@code ingredient_catalog}.
 */
@Service
public class CatalogEnrichmentService {

    private static final Logger log = LoggerFactory.getLogger(CatalogEnrichmentService.class);
    private static final int MAX_CANONICAL_NAME_LENGTH = 160;
    private static final int MIN_SHELF_LIFE_DAYS = 1;
    private static final int MAX_SHELF_LIFE_DAYS = 365;
    private static final int DEFAULT_SHELF_LIFE_DAYS = 7;
    private static final double MAX_MACROS_PER_100G = 105.0;
    private static final double MAX_ATWATER_DRIFT_KCAL = 50.0;

    private static final String SYSTEM_PROMPT = """
            You are a clinical Indian & international nutritionist using IFCT (Indian Food Composition Tables) and USDA FoodData Central.
            Given an ingredient name, return authentic nutritional and storage metadata per 100g of the raw/edible ingredient:
            - canonicalName: clean title-case canonical name (e.g., "Lettuce (Iceberg/Romaine)" or "Makhana (Fox Nuts)").
            - dietaryTag: strictly one of VEG, NON_VEG, or VEGAN.
            - defaultStorageLocation: strictly one of FRIDGE, FREEZER, or PANTRY.
            - storageState: strictly one of RAW, DRY, or COOKED.
            - defaultShelfLifeDays: realistic integer from 1 to 365 (e.g., 5 for Lettuce, 180 for Makhana).
            - isHighProteinPerishable: true only for perishable high-protein items (e.g., paneer, chicken, fish, eggs, tofu, curd), else false.
            - dryToCookedFactor: 1.00 for raw/fresh items; 2.00 to 3.00 for dry grains/legumes/pulses.
            - caloriesPer100g, proteinPer100g, carbsPer100g, fatsPer100g: accurate per-100g values.
            """;

    private final IngredientCatalogRepository ingredientCatalogRepository;
    private final AiProviderRouter aiProviderRouter;
    private final IngredientSearchService ingredientSearchService;
    private final TransactionTemplate requiresNewTx;

    public CatalogEnrichmentService(
            IngredientCatalogRepository ingredientCatalogRepository,
            AiProviderRouter aiProviderRouter,
            IngredientSearchService ingredientSearchService,
            PlatformTransactionManager transactionManager
    ) {
        this.ingredientCatalogRepository = ingredientCatalogRepository;
        this.aiProviderRouter = aiProviderRouter;
        this.ingredientSearchService = ingredientSearchService;
        this.requiresNewTx = new TransactionTemplate(transactionManager);
        this.requiresNewTx.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
    }

    public record EnrichmentResult(IngredientCatalogItem item, boolean created) {
    }

    /**
     * Finds an existing catalog entry by normalized name or enriches and persists a new one via AI.
     */
    public EnrichmentResult enrichOrFind(String rawName) {
        EntityLookupResult lookup = findOrEnrichEntity(rawName);
        return new EnrichmentResult(IngredientCatalogItem.from(lookup.entity()), lookup.created());
    }

    /**
     * Finds an existing {@link IngredientCatalog} by normalized name or enriches and persists it via AI.
     */
    public IngredientCatalog findOrEnrichByName(String rawName) {
        return findOrEnrichEntity(rawName).entity();
    }

    private record EntityLookupResult(IngredientCatalog entity, boolean created) {
    }

    private EntityLookupResult findOrEnrichEntity(String rawName) {
        if (!StringUtils.hasText(rawName)) {
            throw new InvalidCatalogItemException("Ingredient name must not be blank");
        }

        String normalizedInput = normalizeName(rawName);

        // 1. Deduplication First: check exact or normalized base-name equality before calling AI
        Optional<IngredientCatalog> existing = findExactOrBaseMatch(normalizedInput);
        if (existing.isPresent()) {
            return new EntityLookupResult(existing.get(), false);
        }

        // 2. Structured AI Nutrition & Storage Estimation
        String userPrompt = "Provide IFCT/USDA per-100g nutritional and storage metadata for ingredient: " + normalizedInput;
        AiEnrichedIngredientDto aiDto = aiProviderRouter.callStructured(
                SYSTEM_PROMPT,
                userPrompt,
                AiEnrichedIngredientDto.class
        );
        if (aiDto == null) {
            throw new AiProviderException("AI provider returned an empty ingredient enrichment response");
        }

        // 3. Deterministic Physiological Sanity Guard
        String canonicalName = sanitizeCanonicalName(aiDto.canonicalName(), normalizedInput);

        // Re-check canonical name in case AI normalized to an existing row
        Optional<IngredientCatalog> existingCanonical = ingredientCatalogRepository.findFirstByCanonicalNameIgnoreCase(canonicalName);
        if (existingCanonical.isPresent()) {
            return new EntityLookupResult(existingCanonical.get(), false);
        }

        IngredientCatalog candidate = buildGuardedEntity(canonicalName, aiDto);

        // 4. Persist with REQUIRES_NEW race-protection & evict Redis search cache
        EntityLookupResult persisted = persistWithRaceProtection(candidate);
        if (persisted.created()) {
            ingredientSearchService.evictSearchCache();
        }
        return persisted;
    }

    private IngredientCatalog buildGuardedEntity(String canonicalName, AiEnrichedIngredientDto dto) {
        DietaryPreference dietaryTag = dto.dietaryTag() != null ? dto.dietaryTag() : DietaryPreference.VEG;
        StorageLocation storageLocation = dto.defaultStorageLocation() != null
                ? dto.defaultStorageLocation()
                : StorageLocation.PANTRY;
        StorageState storageState = dto.storageState() != null ? dto.storageState() : StorageState.RAW;

        int rawShelfLife = dto.defaultShelfLifeDays() != null ? dto.defaultShelfLifeDays() : DEFAULT_SHELF_LIFE_DAYS;
        int shelfLifeDays = Math.max(MIN_SHELF_LIFE_DAYS, Math.min(MAX_SHELF_LIFE_DAYS, rawShelfLife));

        boolean highProteinPerishable = Boolean.TRUE.equals(dto.isHighProteinPerishable());

        double rawFactor = dto.dryToCookedFactor() != null ? dto.dryToCookedFactor().doubleValue() : 1.0;
        BigDecimal dryToCookedFactor = BigDecimal.valueOf(Math.max(1.0, rawFactor))
                .setScale(2, RoundingMode.HALF_UP);

        double protein = nonNegative(dto.proteinPer100g());
        double carbs = nonNegative(dto.carbsPer100g());
        double fats = nonNegative(dto.fatsPer100g());

        double macroSum = protein + carbs + fats;
        if (macroSum > MAX_MACROS_PER_100G) {
            double scale = MAX_MACROS_PER_100G / macroSum;
            protein *= scale;
            carbs *= scale;
            fats *= scale;
        }

        BigDecimal proteinBd = BigDecimal.valueOf(protein).setScale(2, RoundingMode.HALF_UP);
        BigDecimal carbsBd = BigDecimal.valueOf(carbs).setScale(2, RoundingMode.HALF_UP);
        BigDecimal fatsBd = BigDecimal.valueOf(fats).setScale(2, RoundingMode.HALF_UP);

        double atwaterCalories = proteinBd.doubleValue() * 4.0
                + carbsBd.doubleValue() * 4.0
                + fatsBd.doubleValue() * 9.0;

        double rawCalories = nonNegative(dto.caloriesPer100g());
        double minAllowedCalories = Math.max(0.0, atwaterCalories - MAX_ATWATER_DRIFT_KCAL);
        double maxAllowedCalories = atwaterCalories + MAX_ATWATER_DRIFT_KCAL;
        double reconciledCalories = Math.max(minAllowedCalories, Math.min(maxAllowedCalories, rawCalories));
        BigDecimal caloriesBd = BigDecimal.valueOf(reconciledCalories).setScale(2, RoundingMode.HALF_UP);

        return new IngredientCatalog(
                canonicalName,
                dietaryTag,
                storageLocation,
                storageState,
                shelfLifeDays,
                highProteinPerishable,
                dryToCookedFactor,
                caloriesBd,
                proteinBd,
                carbsBd,
                fatsBd
        );
    }

    private EntityLookupResult persistWithRaceProtection(IngredientCatalog candidate) {
        try {
            IngredientCatalog saved = requiresNewTx.execute(status -> ingredientCatalogRepository.saveAndFlush(candidate));
            return new EntityLookupResult(saved, true);
        } catch (DataIntegrityViolationException ex) {
            log.debug("Concurrent insert detected for '{}', fetching existing catalog entry", candidate.getCanonicalName());
            IngredientCatalog winner = ingredientCatalogRepository.findFirstByCanonicalNameIgnoreCase(candidate.getCanonicalName())
                    .orElseThrow(() -> ex);
            return new EntityLookupResult(winner, false);
        }
    }

    private static double nonNegative(BigDecimal value) {
        if (value == null) {
            return 0.0;
        }
        return Math.max(0.0, value.doubleValue());
    }

    private Optional<IngredientCatalog> findExactOrBaseMatch(String normalizedInput) {
        Optional<IngredientCatalog> exact = ingredientCatalogRepository.findFirstByCanonicalNameIgnoreCase(normalizedInput);
        if (exact.isPresent()) {
            return exact;
        }
        String targetBase = normalizeBaseName(normalizedInput);
        return ingredientCatalogRepository.findAll().stream()
                .filter(item -> normalizeName(item.getCanonicalName()).equalsIgnoreCase(normalizedInput)
                        || normalizeBaseName(item.getCanonicalName()).equals(targetBase))
                .findFirst();
    }

    static String normalizeName(String rawName) {
        return rawName.trim().replaceAll("\\s+", " ");
    }

    static String normalizeBaseName(String rawName) {
        return normalizeName(rawName.replaceAll("\\s*\\([^)]*\\)", ""))
                .toLowerCase(Locale.ROOT);
    }

    private static String sanitizeCanonicalName(String aiCanonicalName, String fallbackNormalizedInput) {
        String candidate = StringUtils.hasText(aiCanonicalName)
                ? normalizeName(aiCanonicalName)
                : toTitleCase(fallbackNormalizedInput);
        if (candidate.length() > MAX_CANONICAL_NAME_LENGTH) {
            candidate = candidate.substring(0, MAX_CANONICAL_NAME_LENGTH).trim();
        }
        return candidate;
    }

    private static String toTitleCase(String input) {
        return Arrays.stream(input.toLowerCase(Locale.ROOT).split(" "))
                .filter(StringUtils::hasText)
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
    }
}
