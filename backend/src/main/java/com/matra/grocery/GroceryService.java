package com.matra.grocery;

import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.IngredientNotFoundException;
import com.matra.meals.MealMacroVerifier;
import com.matra.meals.ProfileRequiredException;
import com.matra.profile.DietaryPreference;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class GroceryService {

    private final GroceryItemRepository groceryItemRepository;
    private final IngredientCatalogRepository ingredientCatalogRepository;
    private final UserProfileRepository userProfileRepository;

    public GroceryService(
            GroceryItemRepository groceryItemRepository,
            IngredientCatalogRepository ingredientCatalogRepository,
            UserProfileRepository userProfileRepository
    ) {
        this.groceryItemRepository = groceryItemRepository;
        this.ingredientCatalogRepository = ingredientCatalogRepository;
        this.userProfileRepository = userProfileRepository;
    }

    @Transactional(readOnly = true)
    public List<GroceryItemDto> listGroceryItems(UUID userId) {
        return groceryItemRepository.findByUserIdOrderByCreatedAtDesc(userId).stream()
                .map(GroceryItemDto::from)
                .toList();
    }

    @Transactional
    public List<GroceryItemDto> addGroceryItems(UUID userId, AddGroceryItemsRequest request) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new ProfileRequiredException("Complete your profile before managing grocery items"));

        DietaryPreference userDietary = profile.getDietaryPreference();
        Set<DietaryPreference> allowedTags = MealMacroVerifier.allowedDietaryTags(userDietary);

        List<GroceryItem> toSave = new ArrayList<>(request.items().size());
        for (AddGroceryItemsRequest.GroceryItemInput input : request.items()) {
            GrocerySource source = input.source() != null ? input.source() : GrocerySource.MACRO_GAP_SUGGESTION;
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
            }

            toSave.add(new GroceryItem(
                    userId,
                    input.ingredientId(),
                    input.itemName().trim(),
                    input.suggestedGrams(),
                    source,
                    itemDietary,
                    false
            ));
        }

        return groceryItemRepository.saveAll(toSave).stream()
                .map(GroceryItemDto::from)
                .toList();
    }
}
