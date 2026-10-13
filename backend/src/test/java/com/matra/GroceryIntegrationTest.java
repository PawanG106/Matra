package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.grocery.AddGroceryItemsRequest;
import com.matra.grocery.GroceryItem;
import com.matra.grocery.GroceryItemRepository;
import com.matra.grocery.GrocerySource;
import com.matra.grocery.spi.QuickCommercePlatform;
import com.matra.grocery.spi.V2QuickCommercePlaceholderRegistry;
import com.matra.inventory.BatchStatus;
import com.matra.inventory.InventoryBatch;
import com.matra.inventory.InventoryBatchRepository;
import com.matra.profile.ActivityLevel;
import com.matra.profile.DietaryPreference;
import com.matra.profile.Gender;
import com.matra.profile.UpsertProfileRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class GroceryIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IngredientCatalogRepository ingredientCatalogRepository;

    @Autowired
    private GroceryItemRepository groceryItemRepository;

    @Autowired
    private InventoryBatchRepository inventoryBatchRepository;

    @Autowired
    private V2QuickCommercePlaceholderRegistry quickCommerceRegistry;

    private record AuthSession(UUID userId, String token) {
    }

    private AuthSession registerUser(String email, DietaryPreference dietaryPreference) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = json.get("token").asText();
        UUID userId = UUID.fromString(json.get("user").get("id").asText());

        UpsertProfileRequest profileReq = new UpsertProfileRequest(
                new BigDecimal("72.0"),
                new BigDecimal("175.0"),
                27,
                Gender.MALE,
                ActivityLevel.MODERATE,
                new BigDecimal("68.0"),
                8,
                dietaryPreference
        );

        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(profileReq)))
                .andExpect(status().isOk());

        return new AuthSession(userId, token);
    }

    private IngredientCatalog findCatalogIngredient(String canonicalName) {
        return ingredientCatalogRepository.findAll().stream()
                .filter(item -> item.getCanonicalName().equalsIgnoreCase(canonicalName))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Missing catalog ingredient: " + canonicalName));
    }

    @Test
    void getGroceryReturnsGroupedItemsOrderedUnpurchasedFirstWithV2Platforms() throws Exception {
        AuthSession session = registerUser("grocery-grouped@matra.app", DietaryPreference.VEG);
        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog tomato = findCatalogIngredient("Tomato");
        IngredientCatalog tofu = findCatalogIngredient("Tofu");

        GroceryItem depletedItem = groceryItemRepository.save(new GroceryItem(
                session.userId(), paneer.getId(), paneer.getCanonicalName(),
                new BigDecimal("200.00"), GrocerySource.DEPLETED, DietaryPreference.VEG, false
        ));
        GroceryItem discardedItem = groceryItemRepository.save(new GroceryItem(
                session.userId(), tomato.getId(), tomato.getCanonicalName(),
                new BigDecimal("150.00"), GrocerySource.DISCARDED, DietaryPreference.VEGAN, false
        ));
        GroceryItem macroGapPurchased = groceryItemRepository.save(new GroceryItem(
                session.userId(), tofu.getId(), tofu.getCanonicalName(),
                new BigDecimal("250.00"), GrocerySource.MACRO_GAP_SUGGESTION, DietaryPreference.VEGAN, true
        ));
        GroceryItem manualBasicItem = groceryItemRepository.save(new GroceryItem(
                session.userId(), null, "Black Pepper",
                null, GrocerySource.MANUAL_BASIC, DietaryPreference.VEG, false
        ));
        groceryItemRepository.flush();

        mockMvc.perform(get("/api/v1/grocery")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.depleted", hasSize(1)))
                .andExpect(jsonPath("$.depleted[0].id").value(depletedItem.getId().toString()))
                .andExpect(jsonPath("$.discarded", hasSize(1)))
                .andExpect(jsonPath("$.discarded[0].id").value(discardedItem.getId().toString()))
                .andExpect(jsonPath("$.macroGapSuggestion", hasSize(1)))
                .andExpect(jsonPath("$.macroGapSuggestion[0].id").value(macroGapPurchased.getId().toString()))
                .andExpect(jsonPath("$.macroGapSuggestion[0].isPurchased").value(true))
                .andExpect(jsonPath("$.manualBasic", hasSize(1)))
                .andExpect(jsonPath("$.manualBasic[0].id").value(manualBasicItem.getId().toString()))
                .andExpect(jsonPath("$.totalCount").value(4))
                .andExpect(jsonPath("$.purchasedCount").value(1))
                .andExpect(jsonPath("$.v2Platforms", containsInAnyOrder("BLINKIT", "ZEPTO", "AMAZON_NOW", "INSTAMART")));

        assertThat(quickCommerceRegistry.isEnabled()).isFalse();
        assertThat(quickCommerceRegistry.getProvider(QuickCommercePlatform.BLINKIT)).isEmpty();
        assertThat(quickCommerceRegistry.supportedPlatforms()).containsExactlyInAnyOrder(QuickCommercePlatform.values());
    }

    @Test
    void postGrocerySupportsSingleAndBatchManualBasicsAndPreventsUnpurchasedDuplicates() throws Exception {
        AuthSession session = registerUser("grocery-manual@matra.app", DietaryPreference.VEG);
        IngredientCatalog paneer = findCatalogIngredient("Paneer");

        // Single-item JSON payload for MANUAL_BASIC
        Map<String, Object> singleRequest = Map.of(
                "itemName", "Olive Oil",
                "source", "MANUAL_BASIC"
        );

        MvcResult firstSingle = mockMvc.perform(post("/api/v1/grocery")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(singleRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].itemName").value("Olive Oil"))
                .andExpect(jsonPath("$[0].source").value("MANUAL_BASIC"))
                .andExpect(jsonPath("$[0].isPurchased").value(false))
                .andReturn();

        String oliveOilId = objectMapper.readTree(firstSingle.getResponse().getContentAsString())
                .get(0).get("id").asText();

        // Duplicate unpurchased manual basic (case-insensitive) should return existing item without inserting
        Map<String, Object> duplicateSingle = Map.of(
                "itemName", "olive oil",
                "source", "MANUAL_BASIC"
        );

        mockMvc.perform(post("/api/v1/grocery")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(duplicateSingle)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(oliveOilId));

        // Batch insertion with a catalog ingredient + duplicate of that same ingredient in the same batch
        AddGroceryItemsRequest batchRequest = new AddGroceryItemsRequest(List.of(
                new AddGroceryItemsRequest.GroceryItemInput(
                        paneer.getId(), paneer.getCanonicalName(), new BigDecimal("200.00"), GrocerySource.DEPLETED
                ),
                new AddGroceryItemsRequest.GroceryItemInput(
                        paneer.getId(), paneer.getCanonicalName(), new BigDecimal("200.00"), GrocerySource.DEPLETED
                )
        ));

        mockMvc.perform(post("/api/v1/grocery")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batchRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(2)));

        assertThat(groceryItemRepository.findByUserIdOrderByCreatedAtDesc(session.userId())).hasSize(2);
    }

    @Test
    void toggleDeleteAndClearPurchasedWorkAsExpected() throws Exception {
        AuthSession session = registerUser("grocery-mutations@matra.app", DietaryPreference.NON_VEG);

        GroceryItem item1 = groceryItemRepository.save(new GroceryItem(
                session.userId(), null, "Sea Salt",
                null, GrocerySource.MANUAL_BASIC, DietaryPreference.NON_VEG, false
        ));
        GroceryItem item2 = groceryItemRepository.save(new GroceryItem(
                session.userId(), null, "Cumin Seeds",
                null, GrocerySource.MANUAL_BASIC, DietaryPreference.NON_VEG, false
        ));
        groceryItemRepository.flush();

        // Toggle item1 false -> true
        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", item1.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(item1.getId().toString()))
                .andExpect(jsonPath("$.isPurchased").value(true));

        // Toggle item1 true -> false, then back to true
        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", item1.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPurchased").value(false));

        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", item1.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPurchased").value(true));

        // Clear purchased removes item1, leaves item2
        mockMvc.perform(delete("/api/v1/grocery/purchased")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isNoContent());

        assertThat(groceryItemRepository.findById(item1.getId())).isEmpty();
        assertThat(groceryItemRepository.findById(item2.getId())).isPresent();

        // Delete item2 directly
        mockMvc.perform(delete("/api/v1/grocery/{id}", item2.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isNoContent());

        assertThat(groceryItemRepository.findById(item2.getId())).isEmpty();
    }

    @Test
    void dietaryLockRejectsNonVegAdditionAndFiltersMacroGapSuggestions() throws Exception {
        AuthSession vegSession = registerUser("grocery-veg-lock@matra.app", DietaryPreference.VEG);
        IngredientCatalog chicken = findCatalogIngredient("Chicken Breast (Raw)");
        IngredientCatalog tofu = findCatalogIngredient("Tofu");

        AddGroceryItemsRequest nonVegReq = new AddGroceryItemsRequest(List.of(
                new AddGroceryItemsRequest.GroceryItemInput(
                        chicken.getId(), chicken.getCanonicalName(), new BigDecimal("250.00"), GrocerySource.MACRO_GAP_SUGGESTION
                )
        ));

        mockMvc.perform(post("/api/v1/grocery")
                        .header("Authorization", "Bearer " + vegSession.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(nonVegReq)))
                .andExpect(status().isUnprocessableEntity());

        // Even if a NON_VEG suggestion row existed in DB, GET /api/v1/grocery filters it out for VEG user
        groceryItemRepository.save(new GroceryItem(
                vegSession.userId(), chicken.getId(), chicken.getCanonicalName(),
                new BigDecimal("250.00"), GrocerySource.MACRO_GAP_SUGGESTION, DietaryPreference.NON_VEG, false
        ));
        groceryItemRepository.save(new GroceryItem(
                vegSession.userId(), tofu.getId(), tofu.getCanonicalName(),
                new BigDecimal("200.00"), GrocerySource.MACRO_GAP_SUGGESTION, DietaryPreference.VEGAN, false
        ));
        groceryItemRepository.flush();

        mockMvc.perform(get("/api/v1/grocery")
                        .header("Authorization", "Bearer " + vegSession.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.macroGapSuggestion", hasSize(1)))
                .andExpect(jsonPath("$.macroGapSuggestion[0].itemName").value("Tofu"))
                .andExpect(jsonPath("$.totalCount").value(1));
    }

    @Test
    void crossUserIsolationReturns403AndMissingItemReturns404() throws Exception {
        AuthSession owner = registerUser("grocery-owner@matra.app", DietaryPreference.VEG);
        AuthSession otherUser = registerUser("grocery-other@matra.app", DietaryPreference.VEG);

        GroceryItem ownerItem = groceryItemRepository.save(new GroceryItem(
                owner.userId(), null, "Turmeric",
                null, GrocerySource.MANUAL_BASIC, DietaryPreference.VEG, false
        ));
        groceryItemRepository.flush();

        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", ownerItem.getId())
                        .header("Authorization", "Bearer " + otherUser.token()))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/grocery/{id}", ownerItem.getId())
                        .header("Authorization", "Bearer " + otherUser.token()))
                .andExpect(status().isForbidden());

        UUID missingId = UUID.randomUUID();
        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", missingId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isNotFound());

        mockMvc.perform(delete("/api/v1/grocery/{id}", missingId)
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isNotFound());
    }

    @Test
    void togglePurchasedAutoRestocksCatalogItemsIntoInventoryBatches() throws Exception {
        AuthSession session = registerUser("grocery-restock@matra.app", DietaryPreference.VEG);
        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog dryRajma = findCatalogIngredient("Dry Rajma");

        GroceryItem paneerItem = groceryItemRepository.save(new GroceryItem(
                session.userId(), paneer.getId(), paneer.getCanonicalName(),
                new BigDecimal("200.00"), GrocerySource.DEPLETED, DietaryPreference.VEG, false
        ));
        // Unlinked item whose name matches Dry Rajma case-insensitively with null suggestedGrams (defaults to 250g)
        GroceryItem rajmaItem = groceryItemRepository.save(new GroceryItem(
                session.userId(), null, "dry rajma",
                null, GrocerySource.MANUAL_BASIC, DietaryPreference.VEG, false
        ));
        groceryItemRepository.flush();

        LocalDate today = LocalDate.now();
        LocalDate expectedPaneerExpiry = today.plusDays(paneer.getDefaultShelfLifeDays());
        LocalDate expectedRajmaExpiry = today.plusDays(dryRajma.getDefaultShelfLifeDays());

        // Check Paneer -> FRIDGE batch with 200g
        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", paneerItem.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPurchased").value(true))
                .andExpect(jsonPath("$.stockedToInventory").value(true))
                .andExpect(jsonPath("$.stockedLocation").value("FRIDGE"))
                .andExpect(jsonPath("$.stockedGrams").value(200))
                .andExpect(jsonPath("$.expectedExpiryDate").value(expectedPaneerExpiry.toString()))
                .andExpect(jsonPath("$.defaultStorageLocation").value("FRIDGE"));

        // Check Dry Rajma -> PANTRY batch with default 250g and resolved ingredientId
        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", rajmaItem.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPurchased").value(true))
                .andExpect(jsonPath("$.ingredientId").value(dryRajma.getId().toString()))
                .andExpect(jsonPath("$.stockedToInventory").value(true))
                .andExpect(jsonPath("$.stockedLocation").value("PANTRY"))
                .andExpect(jsonPath("$.stockedGrams").value(250))
                .andExpect(jsonPath("$.expectedExpiryDate").value(expectedRajmaExpiry.toString()))
                .andExpect(jsonPath("$.defaultStorageLocation").value("PANTRY"));

        List<InventoryBatch> activeBatches = inventoryBatchRepository.findActiveByUserIdOrderByFifo(session.userId());
        assertThat(activeBatches).hasSize(2);
        assertThat(activeBatches).allSatisfy(batch -> assertThat(batch.getStatus()).isEqualTo(BatchStatus.ACTIVE));
    }

    @Test
    void uncheckingPurchasedItemDeletesUntouchedAutoCreatedBatch() throws Exception {
        AuthSession session = registerUser("grocery-undo-restock@matra.app", DietaryPreference.VEG);
        IngredientCatalog paneer = findCatalogIngredient("Paneer");

        GroceryItem paneerItem = groceryItemRepository.save(new GroceryItem(
                session.userId(), paneer.getId(), paneer.getCanonicalName(),
                new BigDecimal("300.00"), GrocerySource.DEPLETED, DietaryPreference.VEG, false
        ));
        groceryItemRepository.flush();

        // Check -> creates ACTIVE batch
        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", paneerItem.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stockedToInventory").value(true));

        assertThat(inventoryBatchRepository.findActiveByUserIdOrderByFifo(session.userId())).hasSize(1);

        // Uncheck -> deletes untouched ACTIVE batch cleanly
        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", paneerItem.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPurchased").value(false))
                .andExpect(jsonPath("$.stockedToInventory").value(false))
                .andExpect(jsonPath("$.stockedLocation").isEmpty())
                .andExpect(jsonPath("$.stockedGrams").isEmpty())
                .andExpect(jsonPath("$.expectedExpiryDate").isEmpty())
                .andExpect(jsonPath("$.defaultStorageLocation").value("FRIDGE"));

        assertThat(inventoryBatchRepository.findActiveByUserIdOrderByFifo(session.userId())).isEmpty();
        GroceryItem reloaded = groceryItemRepository.findById(paneerItem.getId()).orElseThrow();
        assertThat(reloaded.getStockedBatchId()).isNull();
    }

    @Test
    void checkingUntrackedBasicMarksPurchasedWithoutCreatingInventoryBatch() throws Exception {
        AuthSession session = registerUser("grocery-salt@matra.app", DietaryPreference.VEG);

        GroceryItem saltItem = groceryItemRepository.save(new GroceryItem(
                session.userId(), null, "Salt",
                null, GrocerySource.MANUAL_BASIC, DietaryPreference.VEG, false
        ));
        groceryItemRepository.flush();

        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", saltItem.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPurchased").value(true))
                .andExpect(jsonPath("$.stockedToInventory").value(false))
                .andExpect(jsonPath("$.stockedLocation").isEmpty())
                .andExpect(jsonPath("$.stockedGrams").isEmpty())
                .andExpect(jsonPath("$.expectedExpiryDate").isEmpty())
                .andExpect(jsonPath("$.defaultStorageLocation").isEmpty());

        assertThat(inventoryBatchRepository.findActiveByUserIdOrderByFifo(session.userId())).isEmpty();
    }

    @Test
    void bidirectionalNormalizedResolverMatchesVariationsAndAutoStocksToCorrectZones() throws Exception {
        AuthSession session = registerUser("grocery-resolver@matra.app", DietaryPreference.VEGAN);

        IngredientCatalog spinach = findCatalogIngredient("Spinach (Palak)");
        IngredientCatalog tofu = findCatalogIngredient("Tofu");
        IngredientCatalog kabuliChana = findCatalogIngredient("Kabuli Chana (Dry)");
        IngredientCatalog quinoa = findCatalogIngredient("Quinoa (Dry)");
        IngredientCatalog masoorDal = findCatalogIngredient("Masoor Dal (Dry)");

        AddGroceryItemsRequest request = new AddGroceryItemsRequest(List.of(
                new AddGroceryItemsRequest.GroceryItemInput(null, "Spinach", new BigDecimal("200.00"), GrocerySource.MANUAL_BASIC),
                new AddGroceryItemsRequest.GroceryItemInput(null, "Tofu (Firm)", new BigDecimal("300.00"), GrocerySource.MANUAL_BASIC),
                new AddGroceryItemsRequest.GroceryItemInput(null, "Chickpeas (Kabuli Chana)", new BigDecimal("500.00"), GrocerySource.MANUAL_BASIC),
                new AddGroceryItemsRequest.GroceryItemInput(null, "Quinoa", new BigDecimal("500.00"), GrocerySource.MANUAL_BASIC),
                new AddGroceryItemsRequest.GroceryItemInput(null, "Lentils (Masoor Dal)", new BigDecimal("500.00"), GrocerySource.MANUAL_BASIC)
        ));

        MvcResult createResult = mockMvc.perform(post("/api/v1/grocery")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].ingredientId").value(spinach.getId().toString()))
                .andExpect(jsonPath("$[0].defaultStorageLocation").value("FRIDGE"))
                .andExpect(jsonPath("$[1].ingredientId").value(tofu.getId().toString()))
                .andExpect(jsonPath("$[1].defaultStorageLocation").value("FRIDGE"))
                .andExpect(jsonPath("$[2].ingredientId").value(kabuliChana.getId().toString()))
                .andExpect(jsonPath("$[2].defaultStorageLocation").value("PANTRY"))
                .andExpect(jsonPath("$[3].ingredientId").value(quinoa.getId().toString()))
                .andExpect(jsonPath("$[3].defaultStorageLocation").value("PANTRY"))
                .andExpect(jsonPath("$[4].ingredientId").value(masoorDal.getId().toString()))
                .andExpect(jsonPath("$[4].defaultStorageLocation").value("PANTRY"))
                .andReturn();

        JsonNode created = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String[] expectedZones = {"FRIDGE", "FRIDGE", "PANTRY", "PANTRY", "PANTRY"};
        for (int i = 0; i < created.size(); i++) {
            UUID itemId = UUID.fromString(created.get(i).get("id").asText());
            mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", itemId)
                            .header("Authorization", "Bearer " + session.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.isPurchased").value(true))
                    .andExpect(jsonPath("$.stockedToInventory").value(true))
                    .andExpect(jsonPath("$.stockedLocation").value(expectedZones[i]));
        }

        assertThat(inventoryBatchRepository.findActiveByUserIdOrderByFifo(session.userId())).hasSize(5);
    }
}
