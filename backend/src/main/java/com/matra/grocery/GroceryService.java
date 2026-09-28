package com.matra.grocery;

import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.IngredientNotFoundException;
import com.matra.grocery.spi.V2QuickCommercePlaceholderRegistry;
import com.matra.meals.MealMacroVerifier;
import com.matra.meals.ProfileRequiredException;
import com.matra.profile.DietaryPreference;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class GroceryService {

    private final GroceryItemRepository groceryItemRepository;
    private final IngredientCatalogRepository ingredientCatalogRepository;
    private final UserProfileRepository userProfileRepository;
    private final V2QuickCommercePlaceholderRegistry quickCommerceRegistry;

    public GroceryService(
            GroceryItemRepository groceryItemRepository,
            IngredientCatalogRepository ingredientCatalogRepository,
            UserProfileRepository userProfileRepository,
            V2QuickCommercePlaceholderRegistry quickCommerceRegistry
    ) {
        this.groceryItemRepository = groceryItemRepository;
        this.ingredientCatalogRepository = ingredientCatalogRepository;
        this.userProfileRepository = userProfileRepository;
        this.quickCommerceRegistry = quickCommerceRegistry;
    }

    @Transactional(readOnly = true)
    public GroupedGroceryResponse listGroceryItems(UUID userId) {
        Set<DietaryPreference> allowedTags = userProfileRepository.findById(userId)
                .map(UserProfile::getDietaryPreference)
                .map(MealMacroVerifier::allowedDietaryTags)
                .orElse(null);

        List<GroceryItemDto> depleted = new ArrayList<>();
        List<GroceryItemDto> discarded = new ArrayList<>();
        List<GroceryItemDto> macroGapSuggestion = new ArrayList<>();
        List<GroceryItemDto> manualBasic = new ArrayList<>();

        int totalCount = 0;
        int purchasedCount = 0;

        for (GroceryItem item : groceryItemRepository.findAllOrderedForUser(userId)) {
            if (allowedTags != null && !allowedTags.contains(item.getDietaryTag())) {
                continue;
            }
            GroceryItemDto dto = GroceryItemDto.from(item);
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
                quickCommerceRegistry.supportedPlatforms()
        );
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

        return orderedResults.stream()
                .map(GroceryItemDto::from)
                .toList();
    }

    @Transactional
    public GroceryItemDto togglePurchased(UUID userId, UUID itemId) {
        GroceryItem item = findOwnedItem(userId, itemId);
        item.setPurchased(!item.isPurchased());
        return GroceryItemDto.from(groceryItemRepository.save(item));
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
