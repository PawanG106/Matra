package com.matra.meals;

import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageState;
import com.matra.dashboard.MacroBreakdown;
import com.matra.profile.DietaryPreference;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Deterministic post-processor for AI-generated meal options.
 * Enforces inventory grounding, stock clamping, catalog macro recalculation,
 * dry-to-cooked weighing instructions, and dietary-locked protein shortfall suggestions.
 */
@Service
public class MealMacroVerifier {

    public static final String WEIGH_RAW_DRY = "WEIGH_RAW_DRY";
    public static final String WEIGH_AFTER_SOAK_BOIL = "WEIGH_AFTER_SOAK_BOIL";

    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal FAT_KCAL_PER_GRAM = new BigDecimal("9");
    private static final BigDecimal MIN_SUGGESTED_GRAMS = new BigDecimal("50");
    private static final BigDecimal MAX_SUGGESTED_GRAMS = new BigDecimal("250");
    private static final BigDecimal TEN = new BigDecimal("10");
    private static final int MAX_STAPLE_SUGGESTIONS = 4;

    private static final Set<String> COOKED_WEIGHING_MODES = Set.of(
            "COOKED",
            "SOAKED",
            "BOILED",
            "AFTER_SOAK_OR_BOIL",
            "WEIGH_AFTER_SOAK_OR_BOIL",
            "WEIGH_AFTER_SOAK_BOIL"
    );

    private static final Map<DietaryPreference, List<String>> PROTEIN_STAPLES_BY_DIETARY = Map.of(
            DietaryPreference.VEG, List.of("Paneer", "Whey Protein Isolate", "Greek Yogurt", "Soya Chunks (Dry)", "Tofu"),
            DietaryPreference.VEGAN, List.of("Tofu", "Soya Chunks (Dry)", "Moong Dal (Dry)", "Dry Rajma"),
            DietaryPreference.NON_VEG, List.of("Chicken Breast (Raw)", "Whole Eggs", "Egg Whites", "Paneer")
    );

    private final IngredientCatalogRepository ingredientCatalogRepository;

    public MealMacroVerifier(IngredientCatalogRepository ingredientCatalogRepository) {
        this.ingredientCatalogRepository = ingredientCatalogRepository;
    }

    public VerificationResult verify(
            List<LlmMealOption> rawOptions,
            Map<UUID, AggregatedIngredient> inventoryByIngredient,
            MacroBreakdown remainingBudget,
            DietaryPreference dietaryPreference
    ) {
        List<MealOptionDto> verifiedOptions = new ArrayList<>(rawOptions.size());
        for (int i = 0; i < rawOptions.size(); i++) {
            verifiedOptions.add(verifyOption(i + 1, rawOptions.get(i), inventoryByIngredient));
        }

        MealOptionDto bestProteinOption = verifiedOptions.stream()
                .max(Comparator.comparing(option -> option.macros().proteinG()))
                .orElse(null);

        BigDecimal shortfallProteinG = BigDecimal.ZERO;
        int shortfallCalories = 0;
        List<ProteinStapleSuggestion> recommendedStaples = List.of();

        if (bestProteinOption != null && remainingBudget != null) {
            BigDecimal proteinGap = remainingBudget.proteinG().subtract(bestProteinOption.macros().proteinG());
            if (proteinGap.compareTo(BigDecimal.ZERO) > 0) {
                shortfallProteinG = proteinGap.setScale(2, RoundingMode.HALF_UP);
                shortfallCalories = Math.max(0, remainingBudget.calories() - bestProteinOption.macros().calories());
                recommendedStaples = findDietaryLockedProteinStaples(dietaryPreference, shortfallProteinG);
            }
        }

        return new VerificationResult(verifiedOptions, shortfallProteinG, shortfallCalories, recommendedStaples);
    }

    public MealOptionDto verifySingleOption(
            LlmMealOption option,
            Map<UUID, AggregatedIngredient> inventoryByIngredient
    ) {
        return verifyOption(1, option, inventoryByIngredient);
    }

    private MealOptionDto verifyOption(
            int optionIndex,
            LlmMealOption option,
            Map<UUID, AggregatedIngredient> inventoryByIngredient
    ) {
        List<MealIngredientLine> rawIngredients = option.ingredients() != null ? option.ingredients() : List.of();
        List<CookingFatStep> rawFats = option.untrackedFats() != null ? option.untrackedFats() : List.of();
        List<String> cookingSteps = option.cookingSteps() != null ? List.copyOf(option.cookingSteps()) : List.of();

        Map<UUID, BigDecimal> remainingStock = new HashMap<>();
        List<MealIngredientLine> verifiedIngredients = new ArrayList<>();
        BigDecimal totalCalories = BigDecimal.ZERO;
        BigDecimal totalProtein = BigDecimal.ZERO;
        BigDecimal totalCarbs = BigDecimal.ZERO;
        BigDecimal totalFats = BigDecimal.ZERO;
        Set<String> expiringUsed = new LinkedHashSet<>();

        for (MealIngredientLine line : rawIngredients) {
            if (line == null || line.ingredientId() == null || line.storedGramsToDeduct() == null) {
                continue;
            }
            AggregatedIngredient stock = inventoryByIngredient.get(line.ingredientId());
            if (stock == null) {
                continue;
            }
            BigDecimal availableForOption = remainingStock.getOrDefault(line.ingredientId(), stock.availableGrams());
            if (availableForOption.compareTo(BigDecimal.ZERO) <= 0
                    || line.storedGramsToDeduct().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            BigDecimal clampedGrams = line.storedGramsToDeduct().min(availableForOption);
            if (clampedGrams.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            remainingStock.put(line.ingredientId(), availableForOption.subtract(clampedGrams));

            IngredientCatalog catalog = stock.ingredient();
            BigDecimal factor = clampedGrams.divide(HUNDRED, 6, RoundingMode.HALF_UP);

            totalCalories = totalCalories.add(catalog.getCaloriesPer100g().multiply(factor));
            totalProtein = totalProtein.add(catalog.getProteinPer100g().multiply(factor));
            totalCarbs = totalCarbs.add(catalog.getCarbsPer100g().multiply(factor));
            totalFats = totalFats.add(catalog.getFatsPer100g().multiply(factor));

            if (stock.expiringWithin48h()) {
                expiringUsed.add(catalog.getCanonicalName());
            }

            verifiedIngredients.add(buildStateAwareLine(catalog, clampedGrams, line.weighingMode()));
        }

        List<CookingFatStep> verifiedFats = new ArrayList<>();
        for (CookingFatStep fat : rawFats) {
            if (fat == null || fat.grams() == null || fat.grams().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            verifiedFats.add(fat);
            totalCalories = totalCalories.add(fat.grams().multiply(FAT_KCAL_PER_GRAM));
            totalFats = totalFats.add(fat.grams());
        }

        MacroBreakdown macros = new MacroBreakdown(
                totalCalories.setScale(0, RoundingMode.HALF_UP).intValue(),
                totalProtein.setScale(2, RoundingMode.HALF_UP),
                totalCarbs.setScale(2, RoundingMode.HALF_UP),
                totalFats.setScale(2, RoundingMode.HALF_UP)
        );

        int prepMinutes = option.prepTimeMinutes() != null ? option.prepTimeMinutes() : 15;
        List<String> expiringList = List.copyOf(expiringUsed);

        return new MealOptionDto(
                optionIndex,
                option.title(),
                prepMinutes,
                macros,
                List.copyOf(verifiedIngredients),
                List.copyOf(verifiedFats),
                cookingSteps,
                !expiringList.isEmpty(),
                expiringList
        );
    }

    private MealIngredientLine buildStateAwareLine(
            IngredientCatalog catalog,
            BigDecimal storedGramsToDeduct,
            String llmWeighingMode
    ) {
        boolean isDryWithExpansion = catalog.getStorageState() == StorageState.DRY
                && catalog.getDryToCookedFactor() != null
                && catalog.getDryToCookedFactor().compareTo(BigDecimal.ONE) > 0;

        if (!isDryWithExpansion) {
            return new MealIngredientLine(
                    catalog.getId(),
                    catalog.getCanonicalName(),
                    storedGramsToDeduct,
                    storedGramsToDeduct,
                    WEIGH_RAW_DRY,
                    WEIGH_RAW_DRY,
                    null
            );
        }

        BigDecimal expectedCookedGrams = storedGramsToDeduct
                .multiply(catalog.getDryToCookedFactor())
                .setScale(0, RoundingMode.HALF_UP);

        String normalizedMode = llmWeighingMode == null
                ? ""
                : llmWeighingMode.trim().toUpperCase(Locale.ROOT);
        boolean weighAfterCook = COOKED_WEIGHING_MODES.contains(normalizedMode);

        String instruction = weighAfterCook ? WEIGH_AFTER_SOAK_BOIL : WEIGH_RAW_DRY;
        BigDecimal displayGrams = weighAfterCook ? expectedCookedGrams : storedGramsToDeduct;

        return new MealIngredientLine(
                catalog.getId(),
                catalog.getCanonicalName(),
                storedGramsToDeduct,
                displayGrams,
                instruction,
                instruction,
                expectedCookedGrams
        );
    }

    private List<ProteinStapleSuggestion> findDietaryLockedProteinStaples(
            DietaryPreference dietaryPreference,
            BigDecimal shortfallProteinG
    ) {
        List<String> preferredNames = PROTEIN_STAPLES_BY_DIETARY.getOrDefault(
                dietaryPreference,
                PROTEIN_STAPLES_BY_DIETARY.get(DietaryPreference.VEGAN)
        );
        Set<DietaryPreference> allowedTags = allowedDietaryTags(dietaryPreference);

        List<IngredientCatalog> matches = ingredientCatalogRepository.findByCanonicalNameInAndDietaryTagIn(
                preferredNames,
                allowedTags
        );

        Map<String, IngredientCatalog> byName = new LinkedHashMap<>();
        for (IngredientCatalog item : matches) {
            if (allowedTags.contains(item.getDietaryTag())) {
                byName.put(item.getCanonicalName(), item);
            }
        }

        List<ProteinStapleSuggestion> suggestions = new ArrayList<>();
        for (String name : preferredNames) {
            IngredientCatalog catalog = byName.get(name);
            if (catalog == null) {
                continue;
            }
            suggestions.add(new ProteinStapleSuggestion(
                    catalog.getId(),
                    catalog.getCanonicalName(),
                    computeSuggestedGrams(shortfallProteinG, catalog.getProteinPer100g()),
                    catalog.getProteinPer100g(),
                    catalog.getDietaryTag()
            ));
            if (suggestions.size() >= MAX_STAPLE_SUGGESTIONS) {
                break;
            }
        }
        return List.copyOf(suggestions);
    }

    private BigDecimal computeSuggestedGrams(BigDecimal shortfallProteinG, BigDecimal proteinPer100g) {
        if (proteinPer100g == null || proteinPer100g.compareTo(BigDecimal.ZERO) <= 0) {
            return new BigDecimal("100");
        }
        BigDecimal rawGrams = shortfallProteinG.multiply(HUNDRED)
                .divide(proteinPer100g, 0, RoundingMode.CEILING);
        BigDecimal roundedToTen = rawGrams.divide(TEN, 0, RoundingMode.CEILING).multiply(TEN);
        return roundedToTen.max(MIN_SUGGESTED_GRAMS).min(MAX_SUGGESTED_GRAMS);
    }

    public static Set<DietaryPreference> allowedDietaryTags(DietaryPreference preference) {
        return switch (preference) {
            case VEGAN -> Set.of(DietaryPreference.VEGAN);
            case VEG -> Set.of(DietaryPreference.VEG, DietaryPreference.VEGAN);
            case NON_VEG -> Set.of(DietaryPreference.VEG, DietaryPreference.VEGAN, DietaryPreference.NON_VEG);
        };
    }

    public record VerificationResult(
            List<MealOptionDto> options,
            BigDecimal shortfallProteinG,
            int shortfallCalories,
            List<ProteinStapleSuggestion> recommendedProteinStaples
    ) {
    }
}
