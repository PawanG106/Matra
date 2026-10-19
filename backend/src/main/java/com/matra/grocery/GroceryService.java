package com.matra.grocery;

import com.matra.ai.AiProviderException;
import com.matra.ai.AiProviderRouter;
import com.matra.catalog.CatalogEnrichmentService;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.IngredientNotFoundException;
import com.matra.grocery.spi.V2QuickCommercePlaceholderRegistry;
import com.matra.inventory.BatchStatus;
import com.matra.inventory.InventoryBatch;
import com.matra.inventory.InventoryBatchRepository;
import com.matra.meals.MealMacroVerifier;
import com.matra.meals.ProfileRequiredException;
import com.matra.profile.DietaryPreference;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import com.matra.ratelimit.RateLimitService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
public class GroceryService {

    private static final Logger log = LoggerFactory.getLogger(GroceryService.class);
    private static final BigDecimal DEFAULT_SUGGESTED_GRAMS = new BigDecimal("500.00");
    private static final BigDecimal DEFAULT_RESTOCK_GRAMS = new BigDecimal("250.00");
    private static final Pattern NON_VEG_KEYWORDS = Pattern.compile(
            "\\b(chicken|mutton|lamb|goat|fish|salmon|tuna|prawn|shrimp|beef|pork|meat|bacon|ham|turkey|egg|eggs)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern DAIRY_KEYWORDS = Pattern.compile(
            "\\b(paneer|milk|curd|yogurt|dahi|ghee|butter|cheese|whey|casein|cream)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern UNTRACKED_KITCHEN_BASIC_KEYWORDS = Pattern.compile(
            "\\b(salt|pepper|cumin|turmeric|haldi|jeera|dhania|coriander|chili|chilli|mirch|masala|oregano|basil|thyme|rosemary|cinnamon|cardamom|clove|mustard seeds|hing|asafoetida|oil|ghee|butter|vinegar|soy sauce)\\b",
            Pattern.CASE_INSENSITIVE
    );
    private static final Pattern PARENTHETICAL_PATTERN = Pattern.compile("\\(([^)]*)\\)");
    private static final Pattern NON_ALNUM_PATTERN = Pattern.compile("[^a-z0-9]+");

    private final GroceryItemRepository groceryItemRepository;
    private final IngredientCatalogRepository ingredientCatalogRepository;
    private final CatalogEnrichmentService catalogEnrichmentService;
    private final UserProfileRepository userProfileRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final AiProviderRouter aiProviderRouter;
    private final RateLimitService rateLimitService;
    private final V2QuickCommercePlaceholderRegistry quickCommerceRegistry;

    public GroceryService(
            GroceryItemRepository groceryItemRepository,
            IngredientCatalogRepository ingredientCatalogRepository,
            CatalogEnrichmentService catalogEnrichmentService,
            UserProfileRepository userProfileRepository,
            InventoryBatchRepository inventoryBatchRepository,
            AiProviderRouter aiProviderRouter,
            RateLimitService rateLimitService,
            V2QuickCommercePlaceholderRegistry quickCommerceRegistry
    ) {
        this.groceryItemRepository = groceryItemRepository;
        this.ingredientCatalogRepository = ingredientCatalogRepository;
        this.catalogEnrichmentService = catalogEnrichmentService;
        this.userProfileRepository = userProfileRepository;
        this.inventoryBatchRepository = inventoryBatchRepository;
        this.aiProviderRouter = aiProviderRouter;
        this.rateLimitService = rateLimitService;
        this.quickCommerceRegistry = quickCommerceRegistry;
    }

    @Transactional(readOnly = true)
    public GroupedGroceryResponse listGroceryItems(UUID userId) {
        Set<DietaryPreference> allowedTags = userProfileRepository.findById(userId)
                .map(UserProfile::getDietaryPreference)
                .map(MealMacroVerifier::allowedDietaryTags)
                .orElse(null);

        List<GroceryItem> visibleItems = new ArrayList<>();
        Set<UUID> ingredientIds = new HashSet<>();
        Set<UUID> stockedBatchIds = new HashSet<>();
        for (GroceryItem item : groceryItemRepository.findAllOrderedForUser(userId)) {
            if (allowedTags != null && !allowedTags.contains(item.getDietaryTag())) {
                continue;
            }
            visibleItems.add(item);
            if (item.getIngredientId() != null) {
                ingredientIds.add(item.getIngredientId());
            }
            if (item.getStockedBatchId() != null) {
                stockedBatchIds.add(item.getStockedBatchId());
            }
        }

        Map<UUID, IngredientCatalog> ingredientsById = loadIngredientsById(ingredientIds);
        Map<UUID, InventoryBatch> batchesById = loadBatchesById(stockedBatchIds);

        List<GroceryItemDto> depleted = new ArrayList<>();
        List<GroceryItemDto> discarded = new ArrayList<>();
        List<GroceryItemDto> macroGapSuggestion = new ArrayList<>();
        List<GroceryItemDto> manualBasic = new ArrayList<>();

        int totalCount = 0;
        int purchasedCount = 0;

        for (GroceryItem item : visibleItems) {
            GroceryItemDto dto = GroceryItemDto.from(
                    item,
                    item.getStockedBatchId() != null ? batchesById.get(item.getStockedBatchId()) : null,
                    item.getIngredientId() != null ? ingredientsById.get(item.getIngredientId()) : null
            );
            totalCount++;
            if (dto.isPurchased()) {
                purchasedCount++;
            }
            switch (dto.source()) {
                case DEPLETED -> depleted.add(dto);
                case DISCARDED -> discarded.add(dto);
                case MACRO_GAP_SUGGESTION -> macroGapSuggestion.add(dto);
                case MANUAL_BASIC -> manualBasic.add(dto);
            }
        }

        return new GroupedGroceryResponse(
                depleted,
                discarded,
                macroGapSuggestion,
                manualBasic,
                totalCount,
                purchasedCount,
                quickCommerceRegistry.supportedPlatforms(),
                rateLimitService.getRemainingGroceryGenerations(userId)
        );
    }

    @Transactional
    public GroupedGroceryResponse generateAiGroceryList(UUID userId) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new ProfileRequiredException("Complete your profile before generating an AI grocery list"));

        rateLimitService.consumeGroceryGenerationQuota(userId);

        DietaryPreference userDietary = profile.getDietaryPreference();
        Set<DietaryPreference> allowedTags = MealMacroVerifier.allowedDietaryTags(userDietary);

        List<InventoryBatch> activeBatches = inventoryBatchRepository.findActiveByUserIdOrderByFifo(userId);
        List<GroceryItem> allUserItems = groceryItemRepository.findAllOrderedForUser(userId);

        Set<UUID> existingUnpurchasedIngredientIds = new HashSet<>();
        Set<String> existingUnpurchasedNamesLower = new HashSet<>();
        List<String> unpurchasedNames = new ArrayList<>();
        for (GroceryItem existing : allUserItems) {
            if (!existing.isPurchased()) {
                if (existing.getIngredientId() != null) {
                    existingUnpurchasedIngredientIds.add(existing.getIngredientId());
                }
                if (StringUtils.hasText(existing.getItemName())) {
                    existingUnpurchasedNamesLower.add(existing.getItemName().trim().toLowerCase(Locale.ROOT));
                    unpurchasedNames.add(existing.getItemName().trim());
                }
            }
        }

        List<IngredientCatalog> allCatalog = ingredientCatalogRepository.findAll();
        Map<UUID, IngredientCatalog> catalogById = new HashMap<>();
        List<IngredientCatalog> allowedCatalog = new ArrayList<>();
        for (IngredientCatalog catalog : allCatalog) {
            catalogById.put(catalog.getId(), catalog);
            if (allowedTags.contains(catalog.getDietaryTag())) {
                allowedCatalog.add(catalog);
            }
        }

        String systemPrompt = buildAiGrocerySystemPrompt(userDietary);
        String userPrompt = buildAiGroceryUserPrompt(profile, activeBatches, unpurchasedNames, allowedCatalog);

        AiGroceryGenerationResponse aiResponse = aiProviderRouter.callStructured(
                systemPrompt,
                userPrompt,
                AiGroceryGenerationResponse.class
        );

        if (aiResponse == null || aiResponse.items() == null || aiResponse.items().isEmpty()) {
            throw new AiProviderException("AI provider returned no grocery suggestions");
        }

        List<GroceryItem> toSave = new ArrayList<>();
        for (AiGroceryGenerationResponse.AiGroceryItem suggested : aiResponse.items()) {
            if (suggested == null || (!StringUtils.hasText(suggested.itemName()) && suggested.ingredientId() == null)) {
                continue;
            }
            String trimmedName = StringUtils.hasText(suggested.itemName()) ? suggested.itemName().trim() : "";

            IngredientCatalog catalogMatch = null;
            if (suggested.ingredientId() != null) {
                IngredientCatalog byId = catalogById.get(suggested.ingredientId());
                if (byId != null) {
                    if (!allowedTags.contains(byId.getDietaryTag())) {
                        continue;
                    }
                    catalogMatch = byId;
                }
            }

            if (catalogMatch == null && StringUtils.hasText(trimmedName)) {
                IngredientCatalog anyByExactName = resolveCatalogMatch(trimmedName, allCatalog);
                if (anyByExactName != null && !allowedTags.contains(anyByExactName.getDietaryTag())) {
                    continue;
                }
                catalogMatch = resolveCatalogMatch(trimmedName, allowedCatalog);
            }

            UUID ingredientId = null;
            DietaryPreference itemDietary = userDietary;
            String canonicalOrGivenName = trimmedName;

            if (catalogMatch != null) {
                ingredientId = catalogMatch.getId();
                itemDietary = catalogMatch.getDietaryTag();
                canonicalOrGivenName = catalogMatch.getCanonicalName();
            } else {
                if (!StringUtils.hasText(trimmedName) || violatesDietaryPreference(trimmedName, userDietary)) {
                    continue;
                }
            }

            String dedupNameLower = canonicalOrGivenName.toLowerCase(Locale.ROOT);
            if ((ingredientId != null && existingUnpurchasedIngredientIds.contains(ingredientId))
                    || existingUnpurchasedNamesLower.contains(dedupNameLower)) {
                continue;
            }

            BigDecimal grams = (suggested.suggestedGrams() != null && suggested.suggestedGrams().compareTo(BigDecimal.ZERO) > 0)
                    ? suggested.suggestedGrams()
                    : DEFAULT_SUGGESTED_GRAMS;

            GroceryItem created = new GroceryItem(
                    userId,
                    ingredientId,
                    canonicalOrGivenName,
                    grams,
                    GrocerySource.MACRO_GAP_SUGGESTION,
                    itemDietary,
                    false
            );
            toSave.add(created);
            if (ingredientId != null) {
                existingUnpurchasedIngredientIds.add(ingredientId);
            }
            existingUnpurchasedNamesLower.add(dedupNameLower);
        }

        if (!toSave.isEmpty()) {
            groceryItemRepository.saveAll(toSave);
            groceryItemRepository.flush();
        }

        return listGroceryItems(userId);
    }

    private boolean violatesDietaryPreference(String itemName, DietaryPreference dietaryPreference) {
        if (dietaryPreference == DietaryPreference.NON_VEG) {
            return false;
        }
        if (NON_VEG_KEYWORDS.matcher(itemName).find()) {
            return true;
        }
        return dietaryPreference == DietaryPreference.VEGAN && DAIRY_KEYWORDS.matcher(itemName).find();
    }

    private String buildAiGrocerySystemPrompt(DietaryPreference dietaryPreference) {
        return """
                You are Matra's clinical Indian nutrition & smart pantry assistant.
                Generate a practical weekly grocery restock list (5 to 10 items) tailored to the user's daily calorie and protein targets.
                STRICT DIETARY LOCK: The user's dietary preference is %s.
                - If VEGAN: strictly plant-based only. NEVER suggest meat, poultry, fish, seafood, eggs, or any dairy (paneer, milk, curd, yogurt, ghee, butter, cheese, whey).
                - If VEG: strictly vegetarian. NEVER suggest meat, poultry, fish, seafood, or eggs. Dairy and plant foods are allowed.
                - If NON_VEG: meat, poultry, fish, eggs, dairy, and plant foods are all allowed.
                Avoid suggesting items already well-stocked in the user's active inventory or already on their unpurchased grocery list.
                Prefer selecting ingredients from the provided Available Ingredient Catalog and return their exact ingredientId UUID and canonicalName. Set ingredientId to null only if a needed item is not in the catalog.
                """.formatted(dietaryPreference.name());
    }

    private String buildAiGroceryUserPrompt(
            UserProfile profile,
            List<InventoryBatch> activeBatches,
            List<String> unpurchasedNames,
            List<IngredientCatalog> allowedCatalog
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("User Profile:\n");
        sb.append("- Dietary Preference: ").append(profile.getDietaryPreference()).append('\n');
        sb.append("- Daily Calorie Target: ").append(profile.getDailyCalories()).append(" kcal\n");
        sb.append("- Daily Protein Target: ").append(profile.getDailyProteinG()).append(" g\n");
        sb.append("- Daily Carbs Target: ").append(profile.getDailyCarbsG()).append(" g\n");
        sb.append("- Daily Fats Target: ").append(profile.getDailyFatsG()).append(" g\n\n");

        sb.append("Current Active Inventory:\n");
        if (activeBatches.isEmpty()) {
            sb.append("- (Empty fridge/pantry)\n");
        } else {
            for (InventoryBatch batch : activeBatches) {
                sb.append("- ")
                        .append(batch.getIngredient().getCanonicalName())
                        .append(": ")
                        .append(batch.getRemainingGrams())
                        .append("g (expires ")
                        .append(batch.getExpectedExpiryDate())
                        .append(")\n");
            }
        }

        sb.append("\nAlready Unpurchased Grocery Items (do not duplicate):\n");
        if (unpurchasedNames.isEmpty()) {
            sb.append("- (None)\n");
        } else {
            for (String name : unpurchasedNames) {
                sb.append("- ").append(name).append('\n');
            }
        }

        sb.append("\nAvailable Ingredient Catalog (use exact ingredientId when applicable):\n");
        if (allowedCatalog.isEmpty()) {
            sb.append("- (Empty catalog)\n");
        } else {
            for (IngredientCatalog item : allowedCatalog) {
                sb.append("- id=").append(item.getId())
                        .append(" | name=").append(item.getCanonicalName())
                        .append(" | zone=").append(item.getDefaultStorageLocation())
                        .append(" | proteinPer100g=").append(item.getProteinPer100g())
                        .append("g\n");
            }
        }
        return sb.toString();
    }

    @Transactional
    public List<GroceryItemDto> addGroceryItems(UUID userId, AddGroceryItemsRequest request) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new ProfileRequiredException("Complete your profile before managing grocery items"));

        DietaryPreference userDietary = profile.getDietaryPreference();
        Set<DietaryPreference> allowedTags = MealMacroVerifier.allowedDietaryTags(userDietary);

        List<IngredientCatalog> allowedCatalog = ingredientCatalogRepository.findAll().stream()
                .filter(c -> allowedTags.contains(c.getDietaryTag()))
                .collect(Collectors.toCollection(ArrayList::new));

        List<AddGroceryItemsRequest.GroceryItemInput> inputs = request.resolveItems();
        List<GroceryItem> orderedResults = new ArrayList<>(inputs.size());
        List<GroceryItem> newItemsToSave = new ArrayList<>();
        Map<UUID, GroceryItem> pendingByIngredientId = new HashMap<>();
        Map<String, GroceryItem> pendingByNameLower = new HashMap<>();

        for (AddGroceryItemsRequest.GroceryItemInput input : inputs) {
            String trimmedName = input.itemName().trim();
            GrocerySource source = input.source() != null
                    ? input.source()
                    : (input.ingredientId() != null ? GrocerySource.MACRO_GAP_SUGGESTION : GrocerySource.MANUAL_BASIC);
            DietaryPreference itemDietary = userDietary;

            if (input.ingredientId() != null) {
                IngredientCatalog catalog = ingredientCatalogRepository.findById(input.ingredientId())
                        .orElseThrow(() -> new IngredientNotFoundException(input.ingredientId()));

                if (!allowedTags.contains(catalog.getDietaryTag())) {
                    throw new DietaryPreferenceViolationException(
                            "Ingredient '" + catalog.getCanonicalName() + "' (" + catalog.getDietaryTag()
                                    + ") violates user dietary preference " + userDietary
                    );
                }
                itemDietary = catalog.getDietaryTag();

                GroceryItem existing = pendingByIngredientId.get(input.ingredientId());
                if (existing == null) {
                    Optional<GroceryItem> dbExisting = groceryItemRepository
                            .findFirstByUserIdAndIngredientIdAndIsPurchasedFalse(userId, input.ingredientId());
                    if (dbExisting.isPresent()) {
                        existing = dbExisting.get();
                    }
                }
                if (existing != null) {
                    orderedResults.add(existing);
                    continue;
                }

                GroceryItem created = new GroceryItem(
                        userId,
                        input.ingredientId(),
                        trimmedName,
                        input.suggestedGrams(),
                        source,
                        itemDietary,
                        false
                );
                pendingByIngredientId.put(input.ingredientId(), created);
                newItemsToSave.add(created);
                orderedResults.add(created);
            } else {
                IngredientCatalog matchedCatalog = resolveCatalogMatch(trimmedName, allowedCatalog);
                if (matchedCatalog == null) {
                    matchedCatalog = tryEnrichCatalogMatch(trimmedName, allowedTags);
                    if (matchedCatalog != null) {
                        allowedCatalog.add(matchedCatalog);
                    }
                }
                if (matchedCatalog != null) {
                    UUID matchedId = matchedCatalog.getId();
                    itemDietary = matchedCatalog.getDietaryTag();

                    GroceryItem existing = pendingByIngredientId.get(matchedId);
                    if (existing == null) {
                        Optional<GroceryItem> dbExisting = groceryItemRepository
                                .findFirstByUserIdAndIngredientIdAndIsPurchasedFalse(userId, matchedId);
                        if (dbExisting.isPresent()) {
                            existing = dbExisting.get();
                        }
                    }
                    if (existing != null) {
                        orderedResults.add(existing);
                        continue;
                    }

                    GroceryItem created = new GroceryItem(
                            userId,
                            matchedId,
                            trimmedName,
                            input.suggestedGrams(),
                            source,
                            itemDietary,
                            false
                    );
                    pendingByIngredientId.put(matchedId, created);
                    newItemsToSave.add(created);
                    orderedResults.add(created);
                    continue;
                }

                String nameKey = trimmedName.toLowerCase(Locale.ROOT);
                GroceryItem existing = pendingByNameLower.get(nameKey);
                if (existing == null) {
                    Optional<GroceryItem> dbExisting = groceryItemRepository
                            .findFirstByUserIdAndIngredientIdIsNullAndItemNameIgnoreCaseAndIsPurchasedFalse(
                                    userId,
                                    trimmedName
                            );
                    if (dbExisting.isPresent()) {
                        existing = dbExisting.get();
                    }
                }
                if (existing != null) {
                    orderedResults.add(existing);
                    continue;
                }

                GroceryItem created = new GroceryItem(
                        userId,
                        null,
                        trimmedName,
                        input.suggestedGrams(),
                        source,
                        itemDietary,
                        false
                );
                pendingByNameLower.put(nameKey, created);
                newItemsToSave.add(created);
                orderedResults.add(created);
            }
        }

        if (!newItemsToSave.isEmpty()) {
            groceryItemRepository.saveAll(newItemsToSave);
            groceryItemRepository.flush();
        }

        Set<UUID> ingredientIds = new HashSet<>();
        for (GroceryItem item : orderedResults) {
            if (item.getIngredientId() != null) {
                ingredientIds.add(item.getIngredientId());
            }
        }
        Map<UUID, IngredientCatalog> ingredientsById = loadIngredientsById(ingredientIds);

        return orderedResults.stream()
                .map(item -> GroceryItemDto.from(
                        item,
                        null,
                        item.getIngredientId() != null ? ingredientsById.get(item.getIngredientId()) : null
                ))
                .toList();
    }

    /**
     * Toggles a grocery item's purchased state and automatically restocks or reverts
     * a corresponding {@link InventoryBatch} when the item resolves to {@code ingredient_catalog}.
     */
    @Transactional
    public GroceryItemDto togglePurchased(UUID userId, UUID itemId) {
        GroceryItem item = findOwnedItem(userId, itemId);
        boolean nextPurchased = !item.isPurchased();
        item.setPurchased(nextPurchased);

        if (nextPurchased) {
            IngredientCatalog catalog = resolveCatalogForGroceryItem(userId, item);
            InventoryBatch createdBatch = null;
            if (catalog != null) {
                if (item.getIngredientId() == null) {
                    item.setIngredientId(catalog.getId());
                }
                BigDecimal grams = (item.getSuggestedGrams() != null
                        && item.getSuggestedGrams().compareTo(BigDecimal.ZERO) > 0)
                        ? item.getSuggestedGrams()
                        : DEFAULT_RESTOCK_GRAMS;
                LocalDate today = LocalDate.now();
                LocalDate expectedExpiry = today.plusDays(catalog.getDefaultShelfLifeDays());

                InventoryBatch batch = new InventoryBatch(
                        userId,
                        catalog,
                        catalog.getDefaultStorageLocation(),
                        grams,
                        grams,
                        today,
                        expectedExpiry,
                        BatchStatus.ACTIVE
                );
                createdBatch = inventoryBatchRepository.saveAndFlush(batch);
                item.setStockedBatchId(createdBatch.getId());
            } else {
                item.setStockedBatchId(null);
            }

            GroceryItem saved = groceryItemRepository.saveAndFlush(item);
            return GroceryItemDto.from(saved, createdBatch, catalog);
        }

        UUID stockedBatchId = item.getStockedBatchId();
        item.setStockedBatchId(null);
        GroceryItem saved = groceryItemRepository.saveAndFlush(item);

        if (stockedBatchId != null) {
            inventoryBatchRepository.findById(stockedBatchId).ifPresent(batch -> {
                if (batch.getStatus() == BatchStatus.ACTIVE
                        && batch.getRemainingGrams().compareTo(batch.getInitialGrams()) == 0) {
                    inventoryBatchRepository.delete(batch);
                    inventoryBatchRepository.flush();
                }
            });
        }

        IngredientCatalog catalog = saved.getIngredientId() != null
                ? ingredientCatalogRepository.findById(saved.getIngredientId()).orElse(null)
                : null;
        return GroceryItemDto.from(saved, null, catalog);
    }

    private IngredientCatalog resolveCatalogForGroceryItem(UUID userId, GroceryItem item) {
        if (item.getIngredientId() != null) {
            return ingredientCatalogRepository.findById(item.getIngredientId()).orElse(null);
        }
        if (!StringUtils.hasText(item.getItemName())) {
            return null;
        }
        String trimmedName = item.getItemName().trim();
        Set<DietaryPreference> allowedTags = userProfileRepository.findById(userId)
                .map(UserProfile::getDietaryPreference)
                .map(MealMacroVerifier::allowedDietaryTags)
                .orElse(null);

        List<IngredientCatalog> candidates = ingredientCatalogRepository.findAll().stream()
                .filter(c -> allowedTags == null || allowedTags.contains(c.getDietaryTag()))
                .toList();
        IngredientCatalog matched = resolveCatalogMatch(trimmedName, candidates);
        if (matched != null) {
            return matched;
        }
        return tryEnrichCatalogMatch(trimmedName, allowedTags);
    }

    private IngredientCatalog tryEnrichCatalogMatch(String itemName, Set<DietaryPreference> allowedTags) {
        if (!StringUtils.hasText(itemName) || UNTRACKED_KITCHEN_BASIC_KEYWORDS.matcher(itemName).find()) {
            return null;
        }
        try {
            IngredientCatalog enriched = catalogEnrichmentService.findOrEnrichByName(itemName);
            if (enriched != null && (allowedTags == null || allowedTags.contains(enriched.getDietaryTag()))) {
                return enriched;
            }
        } catch (RuntimeException ex) {
            log.warn("On-demand catalog enrichment skipped for '{}': {}", itemName, ex.getMessage());
        }
        return null;
    }

    /**
     * Resolves a free-text or AI-suggested ingredient name against {@code candidates} using:
     * 1. Exact case-insensitive match on {@code canonicalName}
     * 2. Normalized base-name match (stripping parenthetical qualifiers on both sides)
     * 3. Parenthetical-group & bidirectional token-overlap match
     */
    static IngredientCatalog resolveCatalogMatch(String rawName, Collection<IngredientCatalog> candidates) {
        if (!StringUtils.hasText(rawName) || candidates == null || candidates.isEmpty()) {
            return null;
        }
        String trimmed = rawName.trim();

        // 1. Exact case-insensitive match
        for (IngredientCatalog candidate : candidates) {
            if (candidate.getCanonicalName().trim().equalsIgnoreCase(trimmed)) {
                return candidate;
            }
        }

        // 2. Normalized base-name exact match
        String queryBase = normalizeBaseName(trimmed);
        if (!queryBase.isEmpty()) {
            for (IngredientCatalog candidate : candidates) {
                String catalogBase = normalizeBaseName(candidate.getCanonicalName());
                if (catalogBase.equals(queryBase)) {
                    return candidate;
                }
            }
        }

        // 3. Parenthetical qualifier & bidirectional token-subset match
        List<String> queryParentheticals = extractParentheticals(trimmed);
        for (String paren : queryParentheticals) {
            String parenBase = normalizeBaseName(paren);
            if (parenBase.isEmpty()) {
                continue;
            }
            for (IngredientCatalog candidate : candidates) {
                String catalogBase = normalizeBaseName(candidate.getCanonicalName());
                if (catalogBase.equals(parenBase) || candidate.getCanonicalName().trim().equalsIgnoreCase(paren.trim())) {
                    return candidate;
                }
            }
        }

        Set<String> queryTokens = tokenize(queryBase);
        for (String paren : queryParentheticals) {
            queryTokens.addAll(tokenize(paren));
        }
        if (queryTokens.isEmpty()) {
            return null;
        }

        IngredientCatalog bestMatch = null;
        int bestScore = 0;
        for (IngredientCatalog candidate : candidates) {
            Set<String> catalogBaseTokens = tokenize(normalizeBaseName(candidate.getCanonicalName()));
            Set<String> catalogAllTokens = new LinkedHashSet<>(catalogBaseTokens);
            for (String paren : extractParentheticals(candidate.getCanonicalName())) {
                catalogAllTokens.addAll(tokenize(paren));
            }
            if (catalogBaseTokens.isEmpty()) {
                continue;
            }

            boolean queryMatchesCatalogBase = !queryTokens.isEmpty() && catalogBaseTokens.containsAll(queryTokens);
            boolean catalogBaseMatchesQuery = queryTokens.containsAll(catalogBaseTokens);
            boolean queryMatchesCatalogAll = !queryTokens.isEmpty() && catalogAllTokens.containsAll(queryTokens);

            if (queryMatchesCatalogBase || catalogBaseMatchesQuery || queryMatchesCatalogAll) {
                int overlap = 0;
                for (String t : queryTokens) {
                    if (catalogAllTokens.contains(t)) {
                        overlap++;
                    }
                }
                if (overlap > bestScore) {
                    bestScore = overlap;
                    bestMatch = candidate;
                }
            }
        }
        return bestMatch;
    }

    private static String normalizeBaseName(String value) {
        if (!StringUtils.hasText(value)) {
            return "";
        }
        String withoutParens = PARENTHETICAL_PATTERN.matcher(value).replaceAll(" ");
        return NON_ALNUM_PATTERN.matcher(withoutParens.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
    }

    private static List<String> extractParentheticals(String value) {
        List<String> results = new ArrayList<>();
        if (!StringUtils.hasText(value)) {
            return results;
        }
        Matcher matcher = PARENTHETICAL_PATTERN.matcher(value);
        while (matcher.find()) {
            String group = matcher.group(1);
            if (StringUtils.hasText(group)) {
                results.add(group.trim());
            }
        }
        return results;
    }

    private static Set<String> tokenize(String value) {
        Set<String> tokens = new LinkedHashSet<>();
        if (!StringUtils.hasText(value)) {
            return tokens;
        }
        String normalized = NON_ALNUM_PATTERN.matcher(value.toLowerCase(Locale.ROOT)).replaceAll(" ").trim();
        if (normalized.isEmpty()) {
            return tokens;
        }
        tokens.addAll(Arrays.asList(normalized.split("\\s+")));
        return tokens;
    }

    private Map<UUID, IngredientCatalog> loadIngredientsById(Set<UUID> ingredientIds) {
        Map<UUID, IngredientCatalog> map = new HashMap<>();
        if (ingredientIds.isEmpty()) {
            return map;
        }
        for (IngredientCatalog catalog : ingredientCatalogRepository.findAllById(ingredientIds)) {
            map.put(catalog.getId(), catalog);
        }
        return map;
    }

    private Map<UUID, InventoryBatch> loadBatchesById(Set<UUID> batchIds) {
        Map<UUID, InventoryBatch> map = new HashMap<>();
        if (batchIds.isEmpty()) {
            return map;
        }
        for (InventoryBatch batch : inventoryBatchRepository.findAllById(batchIds)) {
            map.put(batch.getId(), batch);
        }
        return map;
    }

    @Transactional
    public void deleteGroceryItem(UUID userId, UUID itemId) {
        GroceryItem item = findOwnedItem(userId, itemId);
        groceryItemRepository.delete(item);
    }

    @Transactional
    public void clearPurchased(UUID userId) {
        groceryItemRepository.deleteByUserIdAndIsPurchasedTrue(userId);
    }

    private GroceryItem findOwnedItem(UUID userId, UUID itemId) {
        GroceryItem item = groceryItemRepository.findById(itemId)
                .orElseThrow(() -> new GroceryItemNotFoundException(itemId));
        if (!item.getUserId().equals(userId)) {
            throw new GroceryAccessDeniedException(itemId);
        }
        return item;
    }
}
