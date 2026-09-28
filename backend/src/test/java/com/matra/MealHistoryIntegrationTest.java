package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.auth.RegisterRequest;
import com.matra.auth.UserRepository;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.dashboard.MacroBreakdown;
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
import com.matra.meals.RescueCheckRequest;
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
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class MealHistoryIntegrationTest {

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

    private UUID seedAndConfirmMeal(
            AuthSession user,
            MealSlot slot,
            String title,
            MacroBreakdown macros,
            List<MealIngredientLine> ingredients,
            List<String> steps
    ) throws Exception {
        UUID sessionId = UUID.randomUUID();
        MealOptionDto option = new MealOptionDto(
                1,
                title,
                15,
                macros,
                ingredients,
                List.of(),
                steps,
                false,
                List.of()
        );
        MealSessionPayload payload = new MealSessionPayload(
                sessionId,
                user.userId(),
                slot,
                false,
                DietaryPreference.VEG,
                new MacroBreakdown(2000, new BigDecimal("130.00"), new BigDecimal("200.00"), new BigDecimal("60.00")),
                List.of(option),
                BigDecimal.ZERO,
                0,
                List.of(),
                null,
                null
        );
        String key = MealGenerationService.SESSION_KEY_PREFIX + sessionId;
        createdRedisKeys.add(key);
        stringRedisTemplate.opsForValue().set(key, objectMapper.writeValueAsString(payload), Duration.ofMinutes(15));

        MvcResult result = mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + user.token())
                        .header("Idempotency-Key", "hist-seed-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ConfirmMealRequest(sessionId, 1, false, null))))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("id").asText());
    }

    @Test
    void getHistoryReturnsChronologicalMealsWithMacroBreakdownAndStockEvaluation() throws Exception {
        AuthSession user = registerUser("history-list");
        upsertVegProfile(user.token());

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog tomato = findCatalogIngredient("Tomato");

        addBatch(user.token(), paneer, new BigDecimal("150.00"), StorageLocation.FRIDGE,
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(4));
        addBatch(user.token(), tomato, new BigDecimal("80.00"), StorageLocation.FRIDGE,
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(4));

        UUID olderMealId = seedAndConfirmMeal(
                user,
                MealSlot.LUNCH,
                "Paneer Tomato Bhurji",
                new MacroBreakdown(320, new BigDecimal("18.50"), new BigDecimal("6.00"), new BigDecimal("24.00")),
                List.of(
                        new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("50.00"), new BigDecimal("50.00"), "WEIGH_RAW_DRY"),
                        new MealIngredientLine(tomato.getId(), tomato.getCanonicalName(), new BigDecimal("80.00"), new BigDecimal("80.00"), "WEIGH_RAW_DRY"),
                        new MealIngredientLine(null, "Salt", new BigDecimal("2.00"), new BigDecimal("2.00"), "UNTRACKED_BASIC")
                ),
                List.of("Saute tomatoes", "Add paneer")
        );

        Thread.sleep(15);

        UUID newerMealId = seedAndConfirmMeal(
                user,
                MealSlot.DINNER,
                "Simple Paneer Fry",
                new MacroBreakdown(200, new BigDecimal("14.00"), new BigDecimal("2.00"), new BigDecimal("15.00")),
                List.of(
                        new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("50.00"), new BigDecimal("50.00"), "WEIGH_RAW_DRY")
                ),
                List.of("Pan sear paneer")
        );

        // Partial restock of tomato (30g) so deficit is 50g for older meal
        addBatch(user.token(), tomato, new BigDecimal("30.00"), StorageLocation.FRIDGE,
                LocalDate.now(), LocalDate.now().plusDays(5));

        mockMvc.perform(get("/api/v1/meals/history")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].id").value(newerMealId.toString()))
                .andExpect(jsonPath("$[0].title").value("Simple Paneer Fry"))
                .andExpect(jsonPath("$[0].mealSlot").value("DINNER"))
                .andExpect(jsonPath("$[0].totalCalories").value(200))
                .andExpect(jsonPath("$[0].totalProteinG").value(14.00))
                .andExpect(jsonPath("$[0].canCookAgain").value(true))
                .andExpect(jsonPath("$[0].missingIngredients", hasSize(0)))
                .andExpect(jsonPath("$[1].id").value(olderMealId.toString()))
                .andExpect(jsonPath("$[1].title").value("Paneer Tomato Bhurji"))
                .andExpect(jsonPath("$[1].canCookAgain").value(false))
                .andExpect(jsonPath("$[1].missingIngredients", hasSize(1)))
                .andExpect(jsonPath("$[1].missingIngredients[0].ingredientId").value(tomato.getId().toString()))
                .andExpect(jsonPath("$[1].missingIngredients[0].ingredientName").value(tomato.getCanonicalName()))
                .andExpect(jsonPath("$[1].missingIngredients[0].requiredGrams").value(80.00))
                .andExpect(jsonPath("$[1].missingIngredients[0].availableGrams").value(30.00))
                .andExpect(jsonPath("$[1].missingIngredients[0].deficitGrams").value(50.00));
    }

    @Test
    void prepareCookAgainHydratesSessionAndHandles409And404And403() throws Exception {
        AuthSession owner = registerUser("history-owner");
        upsertVegProfile(owner.token());
        AuthSession otherUser = registerUser("history-other");
        upsertVegProfile(otherUser.token());

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        addBatch(owner.token(), paneer, new BigDecimal("100.00"), StorageLocation.FRIDGE,
                LocalDate.now().minusDays(1), LocalDate.now().plusDays(4));

        UUID mealLogId = seedAndConfirmMeal(
                owner,
                MealSlot.LUNCH,
                "Grilled Paneer",
                new MacroBreakdown(280, new BigDecimal("18.00"), new BigDecimal("2.00"), new BigDecimal("22.00")),
                List.of(new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "WEIGH_RAW_DRY")),
                List.of("Grill paneer")
        );

        // 404 for unknown mealLogId
        mockMvc.perform(post("/api/v1/meals/history/" + UUID.randomUUID() + "/prepare")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isNotFound());

        // 403 for another user
        mockMvc.perform(post("/api/v1/meals/history/" + mealLogId + "/prepare")
                        .header("Authorization", "Bearer " + otherUser.token()))
                .andExpect(status().isForbidden());

        // 409 when understocked (0g remaining)
        mockMvc.perform(post("/api/v1/meals/history/" + mealLogId + "/prepare")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isConflict());

        // Restock 100g paneer -> 200 OK with hydrated session in Redis
        addBatch(owner.token(), paneer, new BigDecimal("100.00"), StorageLocation.FRIDGE,
                LocalDate.now(), LocalDate.now().plusDays(5));

        MvcResult result = mockMvc.perform(post("/api/v1/meals/history/" + mealLogId + "/prepare")
                        .header("Authorization", "Bearer " + owner.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").isNotEmpty())
                .andExpect(jsonPath("$.mealSlot").value("LUNCH"))
                .andExpect(jsonPath("$.options", hasSize(1)))
                .andExpect(jsonPath("$.options[0].optionIndex").value(0))
                .andExpect(jsonPath("$.options[0].title").value("Grilled Paneer"))
                .andExpect(jsonPath("$.options[0].ingredients", hasSize(1)))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String sessionId = json.get("sessionId").asText();
        String redisKey = MealGenerationService.SESSION_KEY_PREFIX + sessionId;
        createdRedisKeys.add(redisKey);
        assertThat(stringRedisTemplate.opsForValue().get(redisKey)).isNotNull();
    }

    @Test
    void fullCookAgainEndToEndPrepareRescueCheckAndConfirm() throws Exception {
        AuthSession user = registerUser("history-e2e");
        upsertVegProfile(user.token());

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog tomato = findCatalogIngredient("Tomato");

        addBatch(user.token(), paneer, new BigDecimal("100.00"), StorageLocation.FRIDGE,
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(3));
        addBatch(user.token(), tomato, new BigDecimal("100.00"), StorageLocation.FRIDGE,
                LocalDate.now().minusDays(2), LocalDate.now().plusDays(3));

        UUID originalMealLogId = seedAndConfirmMeal(
                user,
                MealSlot.DINNER,
                "Paneer Tomato Skillet",
                new MacroBreakdown(350, new BigDecimal("20.00"), new BigDecimal("7.00"), new BigDecimal("25.00")),
                List.of(
                        new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "WEIGH_RAW_DRY"),
                        new MealIngredientLine(tomato.getId(), tomato.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "WEIGH_RAW_DRY")
                ),
                List.of("Cook tomatoes", "Add paneer and sear")
        );

        // Restock for second cook
        UUID restockedPaneerBatchId = addBatch(user.token(), paneer, new BigDecimal("100.00"), StorageLocation.FRIDGE,
                LocalDate.now(), LocalDate.now().plusDays(5));
        UUID restockedTomatoBatchId = addBatch(user.token(), tomato, new BigDecimal("100.00"), StorageLocation.FRIDGE,
                LocalDate.now(), LocalDate.now().plusDays(5));

        // 1. Prepare Cook Again
        MvcResult prepareResult = mockMvc.perform(post("/api/v1/meals/history/" + originalMealLogId + "/prepare")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andReturn();

        UUID sessionId = UUID.fromString(objectMapper.readTree(prepareResult.getResponse().getContentAsString())
                .get("sessionId").asText());
        createdRedisKeys.add(MealGenerationService.SESSION_KEY_PREFIX + sessionId);
        createdRedisKeys.add(MealGenerationService.USER_ACTIVE_SESSION_KEY_PREFIX + user.userId());

        // Active session recovery after prepare -> 200 OK
        mockMvc.perform(get("/api/v1/meals/sessions/active")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId.toString()))
                .andExpect(jsonPath("$.mealSlot").value("DINNER"))
                .andExpect(jsonPath("$.options[0].title").value("Paneer Tomato Skillet"));

        // 2. Rescue Check
        mockMvc.perform(post("/api/v1/meals/" + sessionId + "/rescue-check")
                        .header("Authorization", "Bearer " + user.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RescueCheckRequest(0))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rescueTriggered").value(false));

        // Active session recovery reflects saved selectedOptionIndex -> 200 OK
        mockMvc.perform(get("/api/v1/meals/sessions/active")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId.toString()))
                .andExpect(jsonPath("$.selectedOptionIndex").value(0));

        // 3. Confirm Meal
        mockMvc.perform(post("/api/v1/meals/confirm")
                        .header("Authorization", "Bearer " + user.token())
                        .header("Idempotency-Key", "cook-again-" + UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new ConfirmMealRequest(sessionId, 0, false, null))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("Paneer Tomato Skillet"))
                .andExpect(jsonPath("$.totalCalories").value(350));

        // Active session cleared after confirm -> 204 No Content
        mockMvc.perform(get("/api/v1/meals/sessions/active")
                        .header("Authorization", "Bearer " + user.token()))
                .andExpect(status().isNoContent());

        // Verify inventory deducted again and new meal_logs row created
        InventoryBatch paneerBatchAfter = inventoryBatchRepository.findById(restockedPaneerBatchId).orElseThrow();
        InventoryBatch tomatoBatchAfter = inventoryBatchRepository.findById(restockedTomatoBatchId).orElseThrow();
        assertThat(paneerBatchAfter.getRemainingGrams()).isEqualByComparingTo("0.00");
        assertThat(paneerBatchAfter.getStatus()).isEqualTo(BatchStatus.DEPLETED);
        assertThat(tomatoBatchAfter.getRemainingGrams()).isEqualByComparingTo("0.00");
        assertThat(tomatoBatchAfter.getStatus()).isEqualTo(BatchStatus.DEPLETED);

        List<MealLog> allLogs = mealLogRepository.findByUserIdOrderByCookedAtDesc(user.userId());
        assertThat(allLogs).hasSize(2);
    }
}
