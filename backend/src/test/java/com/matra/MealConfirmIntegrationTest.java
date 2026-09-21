package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.auth.RegisterRequest;
import com.matra.auth.UserRepository;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.dashboard.MacroBreakdown;
import com.matra.grocery.GroceryItem;
import com.matra.grocery.GroceryItemRepository;
import com.matra.grocery.GrocerySource;
import com.matra.inventory.AddInventoryBatchRequest;
import com.matra.inventory.BatchStatus;
import com.matra.inventory.InventoryBatch;
import com.matra.inventory.InventoryBatchRepository;
import com.matra.meals.ConfirmMealRequest;
import com.matra.meals.MealGenerationService;
import com.matra.meals.MealIngredientLine;
import com.matra.meals.MealLog;
import com.matra.meals.MealLogRepository;
import com.matra.meals.MealOptionDto;
import com.matra.meals.MealSessionPayload;
import com.matra.meals.MealSlot;
import com.matra.meals.RescueSideDishDto;
import com.matra.profile.ActivityLevel;
import com.matra.profile.DietaryPreference;
import com.matra.profile.Gender;
import com.matra.profile.UpsertProfileRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MealConfirmIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private IngredientCatalogRepository ingredientCatalogRepository;

    @Autowired
    private InventoryBatchRepository inventoryBatchRepository;

    @Autowired
    private GroceryItemRepository groceryItemRepository;

    @Autowired
    private MealLogRepository mealLogRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private final List<UUID> createdUserIds = new ArrayList<>();
    private final List<String> createdRedisKeys = new ArrayList<>();

    @AfterEach
    void cleanup() {
        for (String key : createdRedisKeys) {
            stringRedisTemplate.delete(key);
        }
        createdRedisKeys.clear();
        for (UUID userId : createdUserIds) {
            stringRedisTemplate.delete("matra:daily-macros:" + userId + ":" + LocalDate.now());
            userRepository.deleteById(userId);
        }
        createdUserIds.clear();
    }

    private record AuthSession(UUID userId, String token) {
    }

    private AuthSession registerUser(String emailPrefix) throws Exception {
        String email = emailPrefix + "-" + UUID.randomUUID() + "@matra.test";
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        UUID userId = UUID.fromString(json.get("user").get("id").asText());
        String token = json.get("token").asText();
        createdUserIds.add(userId);
        return new AuthSession(userId, token);
    }

    private void upsertVegProfile(String token) throws Exception {
        UpsertProfileRequest profileReq = new UpsertProfileRequest(
                new BigDecimal("72.0"),
                new BigDecimal("176.0"),
                27,
                Gender.MALE,
                ActivityLevel.MODERATE,
                new BigDecimal("68.0"),
                12,
                DietaryPreference.VEG
        );
        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(profileReq)))
                .andExpect(status().isOk());
    }

    private IngredientCatalog findCatalogIngredient(String canonicalName) {
        return ingredientCatalogRepository.findAll().stream()
                .filter(i -> i.getCanonicalName().equals(canonicalName))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing seeded ingredient: " + canonicalName));
    }

    private UUID addBatch(
            String token,
            IngredientCatalog ingredient,
            BigDecimal grams,
            StorageLocation location,
            LocalDate purchaseDate,
            LocalDate expiryDate
    ) throws Exception {
        AddInventoryBatchRequest batchReq = new AddInventoryBatchRequest(
                ingredient.getId(),
                grams,
                location,
                purchaseDate,
                expiryDate
        );
        MvcResult result = mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batchReq)))
                .andExpect(status().isCreated())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("batchId").asText());
    }

    private UUID seedMealSession(MealSessionPayload payload) throws Exception {
        String key = MealGenerationService.SESSION_KEY_PREFIX + payload.sessionId();
        createdRedisKeys.add(key);
        stringRedisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(payload), Duration.ofMinutes(15));
        return payload.sessionId();
    }

    @Test
    void confirmMealSplitsAcrossFifoBatchesAndQueuesDepletedGroceryItemWithoutDuplicates() throws Exception {
        AuthSession user = registerUser("fifo-split");
        upsertVegProfile(user.token());

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog tomato = findCatalogIngredient("Tomato");

        UUID paneerBatch1Id = addBatch(
                user.token(),
                paneer,
                new BigDecimal("100.00"),
                StorageLocation.FRIDGE,
                LocalDate.now().minusDays(3),
                LocalDate.now().plusDays(1)
        );
        UUID paneerBatch2Id = addBatch(
                user.token(),
                paneer,
                new BigDecimal("150.00"),
                StorageLocation.FRIDGE,
                LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(5)
        );
        UUID tomatoBatchId = addBatch(
                user.token(),
                tomato,
                new BigDecimal("100.00"),
                StorageLocation.FRIDGE,
                LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(4)
        );

        UUID sessionId = UUID.randomUUID();
        MealOptionDto option = new MealOptionDto(
                1,
                "Paneer Bhurji",
                15,
                new MacroBreakdown(400, new BigDecimal("25.00"), new BigDecimal("8.00"), new BigDecimal("30.00")),
                List.of(
                        new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("130.00"), new BigDecimal("130.00"), "WEIGH_RAW_DRY"),
                        new MealIngredientLine(tomato.getId(), tomato.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "WEIGH_RAW_DRY"),
                        new MealIngredientLine(null, "Turmeric Powder", new BigDecimal("3.00"), new BigDecimal("3.00"), "UNTRACKED_BASIC")
                ),
                List.of(),
                List.of("Saute tomatoes and spices", "Crumble paneer and cook 5 mins"),
                true,
                List.of(paneer.getCanonicalName())
        );
        seedMealSession(new MealSessionPayload(
                sessionId,
                user.userId(),
                MealSlot.LUNCH,
                true,
                DietaryPreference.VEG,
                new MacroBreakdown(2000, new BigDecimal("130.00"), new BigDecimal("200.00"), new BigDecimal("60.00")),
                List.of(option),
                BigDecimal.ZERO,
                0,
                List.of(),
                1,
                null
        ));

        ConfirmMealRequest request = new ConfirmMealRequest(sessionId, 1, false, null);
        mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + user.token())
                        .header("Idempotency-Key", "confirm-fifo-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Paneer Bhurji"))
                .andExpect(jsonPath("$.totalCalories").value(400))
                .andExpect(jsonPath("$.items", hasSize(3)))
                .andExpect(jsonPath("$.items[0].batchDeductions", hasSize(2)))
                .andExpect(jsonPath("$.items[0].batchDeductions[0].batchId").value(paneerBatch1Id.toString()))
                .andExpect(jsonPath("$.items[0].batchDeductions[0].deductedGrams").value(100.0))
                .andExpect(jsonPath("$.items[0].batchDeductions[1].batchId").value(paneerBatch2Id.toString()))
                .andExpect(jsonPath("$.items[0].batchDeductions[1].deductedGrams").value(30.0))
                .andExpect(jsonPath("$.items[2].weighingMode").value("UNTRACKED_BASIC"))
                .andExpect(jsonPath("$.items[2].batchDeductions", hasSize(0)))
                .andExpect(jsonPath("$.macroSummary.consumed.calories").value(400));

        InventoryBatch b1 = inventoryBatchRepository.findById(paneerBatch1Id).orElseThrow();
        InventoryBatch b2 = inventoryBatchRepository.findById(paneerBatch2Id).orElseThrow();
        InventoryBatch tb = inventoryBatchRepository.findById(tomatoBatchId).orElseThrow();

        assertThat(b1.getStatus()).isEqualTo(BatchStatus.DEPLETED);
        assertThat(b1.getRemainingGrams()).isEqualByComparingTo("0.00");
        assertThat(b2.getStatus()).isEqualTo(BatchStatus.ACTIVE);
        assertThat(b2.getRemainingGrams()).isEqualByComparingTo("120.00");
        assertThat(tb.getStatus()).isEqualTo(BatchStatus.DEPLETED);
        assertThat(tb.getRemainingGrams()).isEqualByComparingTo("0.00");

        // Tomato hit 0g total active stock -> queued in grocery_items; Paneer still has 120g -> not queued
        List<GroceryItem> groceryItems = groceryItemRepository.findByUserIdOrderByCreatedAtDesc(user.userId());
        assertThat(groceryItems).hasSize(1);
        assertThat(groceryItems.get(0).getIngredientId()).isEqualTo(tomato.getId());
        assertThat(groceryItems.get(0).getSource()).isEqualTo(GrocerySource.DEPLETED);
        assertThat(groceryItems.get(0).isPurchased()).isFalse();

        // Session consumed from Redis
        assertThat(stringRedisTemplate.opsForValue().get(MealGenerationService.SESSION_KEY_PREFIX + sessionId)).isNull();
    }

    @Test
    void confirmMealIncludesRescueSideDishAndSupportsIdempotencyReplay() throws Exception {
        AuthSession user = registerUser("rescue-idempotent");
        upsertVegProfile(user.token());

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        UUID paneerBatchId = addBatch(
                user.token(),
                paneer,
                new BigDecimal("250.00"),
                StorageLocation.FRIDGE,
                LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(1)
        );

        UUID sessionId = UUID.randomUUID();
        MealOptionDto option = new MealOptionDto(
                1,
                "Grilled Paneer Bowl",
                15,
                new MacroBreakdown(500, new BigDecimal("36.00"), new BigDecimal("10.00"), new BigDecimal("35.00")),
                List.of(new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("210.00"), new BigDecimal("210.00"), "WEIGH_RAW_DRY")),
                List.of(),
                List.of("Grill paneer cubes"),
                true,
                List.of(paneer.getCanonicalName())
        );
        RescueSideDishDto rescueSide = new RescueSideDishDto(
                "Quick Spiced Paneer Bites",
                5,
                new MacroBreakdown(105, new BigDecimal("7.20"), new BigDecimal("1.00"), new BigDecimal("8.00")),
                List.of(new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("40.00"), new BigDecimal("40.00"), "WEIGH_RAW_DRY")),
                List.of(),
                List.of("Toss remaining 40g paneer with chaat masala")
        );
        seedMealSession(new MealSessionPayload(
                sessionId,
                user.userId(),
                MealSlot.DINNER,
                true,
                DietaryPreference.VEG,
                new MacroBreakdown(2000, new BigDecimal("130.00"), new BigDecimal("200.00"), new BigDecimal("60.00")),
                List.of(option),
                BigDecimal.ZERO,
                0,
                List.of(),
                1,
                rescueSide
        ));

        ConfirmMealRequest request = new ConfirmMealRequest(sessionId, 1, true, null);
        MvcResult firstResult = mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + user.token())
                        .header("Idempotency-Key", "idem-rescue-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rescueSideTitle").value("Quick Spiced Paneer Bites"))
                .andExpect(jsonPath("$.totalCalories").value(605))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].isRescueItem").value(false))
                .andExpect(jsonPath("$.items[1].isRescueItem").value(true))
                .andExpect(jsonPath("$.cookingSteps", hasSize(2)))
                .andExpect(jsonPath("$.macroSummary.consumed.calories").value(605))
                .andReturn();

        InventoryBatch batch = inventoryBatchRepository.findById(paneerBatchId).orElseThrow();
        assertThat(batch.getStatus()).isEqualTo(BatchStatus.DEPLETED);
        assertThat(batch.getRemainingGrams()).isEqualByComparingTo("0.00");

        // Replay with same Idempotency-Key must return identical MealLogDto without failing on deleted Redis session or 0g stock
        MvcResult replayResult = mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + user.token())
                        .header("Idempotency-Key", "idem-rescue-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode firstJson = objectMapper.readTree(firstResult.getResponse().getContentAsString());
        JsonNode replayJson = objectMapper.readTree(replayResult.getResponse().getContentAsString());
        assertThat(replayJson.get("id")).isEqualTo(firstJson.get("id"));
        assertThat(replayJson.get("totalCalories")).isEqualTo(firstJson.get("totalCalories"));
        assertThat(mealLogRepository.findByUserIdAndIdempotencyKey(user.userId(), "idem-rescue-1")).isPresent();
    }

    @Test
    void confirmMealRollsBackOnInsufficientInventoryMidTransaction() throws Exception {
        AuthSession user = registerUser("rollback-409");
        upsertVegProfile(user.token());

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog tomato = findCatalogIngredient("Tomato");

        UUID paneerBatchId = addBatch(
                user.token(),
                paneer,
                new BigDecimal("200.00"),
                StorageLocation.FRIDGE,
                LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(3)
        );
        UUID tomatoBatchId = addBatch(
                user.token(),
                tomato,
                new BigDecimal("50.00"),
                StorageLocation.FRIDGE,
                LocalDate.now().minusDays(1),
                LocalDate.now().plusDays(3)
        );

        UUID sessionId = UUID.randomUUID();
        MealOptionDto option = new MealOptionDto(
                1,
                "Paneer Tomato Curry",
                20,
                new MacroBreakdown(450, new BigDecimal("28.00"), new BigDecimal("12.00"), new BigDecimal("32.00")),
                List.of(
                        new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("150.00"), new BigDecimal("150.00"), "WEIGH_RAW_DRY"),
                        new MealIngredientLine(tomato.getId(), tomato.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "WEIGH_RAW_DRY")
                ),
                List.of(),
                List.of("Cook paneer and tomato"),
                false,
                List.of()
        );
        seedMealSession(new MealSessionPayload(
                sessionId,
                user.userId(),
                MealSlot.DINNER,
                false,
                DietaryPreference.VEG,
                new MacroBreakdown(2000, new BigDecimal("130.00"), new BigDecimal("200.00"), new BigDecimal("60.00")),
                List.of(option),
                BigDecimal.ZERO,
                0,
                List.of(),
                1,
                null
        ));

        ConfirmMealRequest request = new ConfirmMealRequest(sessionId, 1, false, null);
        mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + user.token())
                        .header("Idempotency-Key", "rollback-key-1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isConflict());

        // Verify complete rollback: no MealLog created, paneer batch still 200g, tomato batch still 50g
        assertThat(mealLogRepository.findByUserIdAndIdempotencyKey(user.userId(), "rollback-key-1")).isEmpty();
        InventoryBatch paneerBatch = inventoryBatchRepository.findById(paneerBatchId).orElseThrow();
        InventoryBatch tomatoBatch = inventoryBatchRepository.findById(tomatoBatchId).orElseThrow();
        assertThat(paneerBatch.getRemainingGrams()).isEqualByComparingTo("200.00");
        assertThat(paneerBatch.getStatus()).isEqualTo(BatchStatus.ACTIVE);
        assertThat(tomatoBatch.getRemainingGrams()).isEqualByComparingTo("50.00");
        assertThat(tomatoBatch.getStatus()).isEqualTo(BatchStatus.ACTIVE);
    }

    @Test
    void confirmMealValidatesIdempotencyKeySessionExistenceAndOwnership() throws Exception {
        AuthSession owner = registerUser("owner");
        AuthSession otherUser = registerUser("other");

        UUID missingSessionId = UUID.randomUUID();
        ConfirmMealRequest missingKeyReq = new ConfirmMealRequest(missingSessionId, 1, false, null);

        // Missing Idempotency-Key -> 400
        mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + owner.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(missingKeyReq)))
                .andExpect(status().isBadRequest());

        // Missing session -> 404
        mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + owner.token())
                        .header("Idempotency-Key", "missing-session-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(missingKeyReq)))
                .andExpect(status().isNotFound());

        // Wrong user -> 403
        UUID ownedSessionId = UUID.randomUUID();
        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        MealOptionDto option = new MealOptionDto(
                1,
                "Paneer Tikka",
                15,
                new MacroBreakdown(300, new BigDecimal("20.00"), new BigDecimal("5.00"), new BigDecimal("22.00")),
                List.of(new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "WEIGH_RAW_DRY")),
                List.of(),
                List.of("Grill paneer"),
                false,
                List.of()
        );
        seedMealSession(new MealSessionPayload(
                ownedSessionId,
                owner.userId(),
                MealSlot.LUNCH,
                false,
                DietaryPreference.VEG,
                new MacroBreakdown(2000, new BigDecimal("130.00"), new BigDecimal("200.00"), new BigDecimal("60.00")),
                List.of(option),
                BigDecimal.ZERO,
                0,
                List.of(),
                1,
                null
        ));

        ConfirmMealRequest wrongUserReq = new ConfirmMealRequest(ownedSessionId, 1, false, null);
        mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + otherUser.token())
                        .header("Idempotency-Key", "wrong-user-key")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(wrongUserReq)))
                .andExpect(status().isForbidden());
    }
}
