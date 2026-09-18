package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.grocery.GroceryItem;
import com.matra.grocery.GroceryItemRepository;
import com.matra.grocery.GrocerySource;
import com.matra.inventory.AddInventoryBatchRequest;
import com.matra.inventory.UpdateBatchGramsRequest;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InventoryBatchMutationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IngredientCatalogRepository ingredientCatalogRepository;

    @Autowired
    private GroceryItemRepository groceryItemRepository;

    private record AuthSession(UUID userId, String token) {
    }

    private AuthSession registerUser(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new AuthSession(
                UUID.fromString(json.get("user").get("id").asText()),
                json.get("token").asText()
        );
    }

    private IngredientCatalog findCatalogIngredient(String canonicalName) {
        return ingredientCatalogRepository.findAll().stream()
                .filter(i -> i.getCanonicalName().equals(canonicalName))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing seeded ingredient: " + canonicalName));
    }

    private UUID createBatch(String token, IngredientCatalog ingredient, BigDecimal grams, StorageLocation location, LocalDate purchaseDate, LocalDate expiryDate) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                ingredient.getId(),
                                grams,
                                location,
                                purchaseDate,
                                expiryDate
                        ))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("batchId").asText());
    }

    @Test
    void quickEditGramsUpdatesRemainingGramsWithoutQueuingGroceryItem() throws Exception {
        AuthSession session = registerUser("mutation-edit@matra.app");
        IngredientCatalog paneer = findCatalogIngredient("Paneer");

        UUID batchId = createBatch(session.token(), paneer, new BigDecimal("200.00"), StorageLocation.FRIDGE, null, null);

        mockMvc.perform(patch("/api/v1/inventory/batches/{batchId}", batchId)
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateBatchGramsRequest(new BigDecimal("120.00")))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchId").value(batchId.toString()))
                .andExpect(jsonPath("$.initialGrams").value(200.00))
                .andExpect(jsonPath("$.remainingGrams").value(120.00))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zones.FRIDGE", hasSize(1)))
                .andExpect(jsonPath("$.zones.FRIDGE[0].totalRemainingGrams").value(120.00));

        assertThat(groceryItemRepository.findByUserIdOrderByCreatedAtDesc(session.userId())).isEmpty();
    }

    @Test
    void quickEditGramsToZeroTransitionsToDepletedAndQueuesGroceryItem() throws Exception {
        AuthSession session = registerUser("mutation-deplete@matra.app");
        IngredientCatalog tofu = findCatalogIngredient("Tofu");

        UUID batchId = createBatch(session.token(), tofu, new BigDecimal("250.00"), StorageLocation.FRIDGE, null, null);

        mockMvc.perform(patch("/api/v1/inventory/batches/{batchId}", batchId)
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateBatchGramsRequest(BigDecimal.ZERO))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchId").value(batchId.toString()))
                .andExpect(jsonPath("$.remainingGrams").value(0))
                .andExpect(jsonPath("$.status").value("DEPLETED"));

        mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zones.FRIDGE", hasSize(0)))
                .andExpect(jsonPath("$.counts.FRIDGE").value(0));

        List<GroceryItem> groceryItems = groceryItemRepository.findByUserIdOrderByCreatedAtDesc(session.userId());
        assertThat(groceryItems).hasSize(1);
        GroceryItem item = groceryItems.get(0);
        assertThat(item.getSource()).isEqualTo(GrocerySource.DEPLETED);
        assertThat(item.getItemName()).isEqualTo("Tofu");
        assertThat(item.getIngredientId()).isEqualTo(tofu.getId());
        assertThat(item.getSuggestedGrams()).isEqualByComparingTo("250.00");
        assertThat(item.getDietaryTag()).isEqualTo(tofu.getDietaryTag());
        assertThat(item.isPurchased()).isFalse();

        // Mutating an already-DEPLETED batch returns 409 Conflict
        mockMvc.perform(patch("/api/v1/inventory/batches/{batchId}", batchId)
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateBatchGramsRequest(new BigDecimal("50.00")))))
                .andExpect(status().isConflict());
    }

    @Test
    void discardSpoiledBatchTransitionsToDiscardedAndQueuesGroceryItem() throws Exception {
        AuthSession session = registerUser("mutation-discard@matra.app");
        IngredientCatalog chicken = findCatalogIngredient("Chicken Breast (Raw)");

        UUID batchId = createBatch(session.token(), chicken, new BigDecimal("500.00"), StorageLocation.FREEZER, null, null);

        mockMvc.perform(post("/api/v1/inventory/batches/{batchId}/discard", batchId)
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.batchId").value(batchId.toString()))
                .andExpect(jsonPath("$.remainingGrams").value(0))
                .andExpect(jsonPath("$.status").value("DISCARDED"));

        mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zones.FREEZER", hasSize(0)))
                .andExpect(jsonPath("$.counts.FREEZER").value(0));

        List<GroceryItem> groceryItems = groceryItemRepository.findByUserIdOrderByCreatedAtDesc(session.userId());
        assertThat(groceryItems).hasSize(1);
        GroceryItem item = groceryItems.get(0);
        assertThat(item.getSource()).isEqualTo(GrocerySource.DISCARDED);
        assertThat(item.getItemName()).isEqualTo("Chicken Breast (Raw)");
        assertThat(item.getIngredientId()).isEqualTo(chicken.getId());
        assertThat(item.getSuggestedGrams()).isEqualByComparingTo("500.00");
        assertThat(item.getDietaryTag()).isEqualTo(chicken.getDietaryTag());
        assertThat(item.isPurchased()).isFalse();
    }

    @Test
    void urgentExpiringBatchesFiltersWithin48HoursAndOrdersEarliestFirst() throws Exception {
        AuthSession session = registerUser("mutation-urgent@matra.app");
        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog tofu = findCatalogIngredient("Tofu");
        IngredientCatalog dryRajma = findCatalogIngredient("Dry Rajma");

        LocalDate today = LocalDate.now();

        // +3 days: excluded from urgentExpiringBatches
        createBatch(session.token(), dryRajma, new BigDecimal("400.00"), StorageLocation.PANTRY, today, today.plusDays(3));
        // +2 days: included (last in urgentExpiringBatches)
        UUID plus2Id = createBatch(session.token(), tofu, new BigDecimal("150.00"), StorageLocation.FRIDGE, today, today.plusDays(2));
        // today: included (first in urgentExpiringBatches)
        UUID todayId = createBatch(session.token(), paneer, new BigDecimal("200.00"), StorageLocation.FRIDGE, today, today);
        // +1 day: included (second in urgentExpiringBatches)
        UUID plus1Id = createBatch(session.token(), paneer, new BigDecimal("100.00"), StorageLocation.FRIDGE, today, today.plusDays(1));

        mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.urgentExpiringBatches", hasSize(3)))
                .andExpect(jsonPath("$.urgentExpiringBatches[0].batchId").value(todayId.toString()))
                .andExpect(jsonPath("$.urgentExpiringBatches[0].daysUntilExpiry").value(0))
                .andExpect(jsonPath("$.urgentExpiringBatches[1].batchId").value(plus1Id.toString()))
                .andExpect(jsonPath("$.urgentExpiringBatches[1].daysUntilExpiry").value(1))
                .andExpect(jsonPath("$.urgentExpiringBatches[2].batchId").value(plus2Id.toString()))
                .andExpect(jsonPath("$.urgentExpiringBatches[2].daysUntilExpiry").value(2));
    }

    @Test
    void negativeGramsReturnsBadRequestAndCrossUserMutationReturnsForbidden() throws Exception {
        AuthSession owner = registerUser("mutation-owner@matra.app");
        AuthSession otherUser = registerUser("mutation-other@matra.app");
        IngredientCatalog paneer = findCatalogIngredient("Paneer");

        UUID batchId = createBatch(owner.token(), paneer, new BigDecimal("200.00"), StorageLocation.FRIDGE, null, null);

        // Negative grams -> 400 Bad Request
        mockMvc.perform(patch("/api/v1/inventory/batches/{batchId}", batchId)
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateBatchGramsRequest(new BigDecimal("-1.00")))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.remainingGrams").exists());

        // Cross-user PATCH -> 403 Forbidden
        mockMvc.perform(patch("/api/v1/inventory/batches/{batchId}", batchId)
                        .header("Authorization", "Bearer " + otherUser.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new UpdateBatchGramsRequest(new BigDecimal("50.00")))))
                .andExpect(status().isForbidden());

        // Cross-user discard -> 403 Forbidden
        mockMvc.perform(post("/api/v1/inventory/batches/{batchId}/discard", batchId)
                        .header("Authorization", "Bearer " + otherUser.token()))
                .andExpect(status().isForbidden());

        // Non-existent batch -> 404 Not Found
        mockMvc.perform(post("/api/v1/inventory/batches/{batchId}/discard", UUID.randomUUID())
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isNotFound());
    }
}
