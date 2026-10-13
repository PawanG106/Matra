package com.matra.grocery;

import com.matra.ai.AiProviderException;
import com.matra.ai.AiProviderRouter;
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
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class GroceryService {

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

    private final GroceryItemRepository groceryItemRepository;
    private final IngredientCatalogRepository ingredientCatalogRepository;
    private final UserProfileRepository userProfileRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final AiProviderRouter aiProviderRouter;
    private final RateLimitService rateLimitService;
    private final V2QuickCommercePlaceholderRegistry quickCommerceRegistry;

    public GroceryService(
            GroceryItemRepository groceryItemRepository,
            IngredientCatalogRepository ingredientCatalogRepository,
            UserProfileRepository userProfileRepository,
            InventoryBatchRepository inventoryBatchRepository,
            AiProviderRouter aiProviderRouter,
            RateLimitService rateLimitService,
            V2QuickCommercePlaceholderRegistry quickCommerceRegistry
    ) {
        this.groceryItemRepository = groceryItemRepository;
        this.ingredientCatalogRepository = ingredientCatalogRepository;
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

        String systemPrompt = buildAiGrocerySystemPrompt(userDietary);
        String userPrompt = buildAiGroceryUserPrompt(profile, activeBatches, unpurchasedNames);

        AiGroceryGenerationResponse aiResponse = aiProviderRouter.callStructured(
                systemPrompt,
                userPrompt,
                AiGroceryGenerationResponse.class
        );

        if (aiResponse == null || aiResponse.items() == null || aiResponse.items().isEmpty()) {
            throw new AiProviderException("AI provider returned no grocery suggestions");
        }

        Map<String, IngredientCatalog> catalogByNameLower = new HashMap<>();
        for (IngredientCatalog catalog : ingredientCatalogRepository.findAll()) {
            catalogByNameLower.putIfAbsent(catalog.getCanonicalName().trim().toLowerCase(Locale.ROOT), catalog);
        }

        List<GroceryItem> toSave = new ArrayList<>();
        for (AiGroceryGenerationResponse.AiGroceryItem suggested : aiResponse.items()) {
            if (suggested == null || !StringUtils.hasText(suggested.itemName())) {
                continue;
            }
            String trimmedName = suggested.itemName().trim();
            String nameLower = trimmedName.toLowerCase(Locale.ROOT);

            IngredientCatalog catalogMatch = catalogByNameLower.get(nameLower);
            UUID ingredientId = null;
            DietaryPreference itemDietary = userDietary;
            String canonicalOrGivenName = trimmedName;

            if (catalogMatch != null) {
                if (!allowedTags.contains(catalogMatch.getDietaryTag())) {
                    continue;
                }
                ingredientId = catalogMatch.getId();
                itemDietary = catalogMatch.getDietaryTag();
                canonicalOrGivenName = catalogMatch.getCanonicalName();
            } else if (violatesDietaryPreference(trimmedName, userDietary)) {
                continue;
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
                """.formatted(dietaryPreference.name());
    }

    private String buildAiGroceryUserPrompt(
            UserProfile profile,
            List<InventoryBatch> activeBatches,
            List<String> unpurchasedNames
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
        return sb.toString();
    }

    @Transactional
    public List<GroceryItemDto> addGroceryItems(UUID userId, AddGroceryItemsRequest request) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new ProfileRequiredException("Complete your profile before managing grocery items"));

        DietaryPreference userDietary = profile.getDietaryPreference();
        Set<DietaryPreference> allowedTags = MealMacroVerifier.allowedDietaryTags(userDietary);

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

        if (allowedTags != null) {
            return ingredientCatalogRepository
                    .findFirstByCanonicalNameIgnoreCaseAndDietaryTagIn(trimmedName, allowedTags)
                    .orElse(null);
        }
        return ingredientCatalogRepository
                .findFirstByCanonicalNameIgnoreCase(trimmedName)
                .orElse(null);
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
