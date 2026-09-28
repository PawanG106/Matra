package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.ai.AiProviderRouter;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.inventory.AddInventoryBatchRequest;
import com.matra.meals.CookingFatStep;
import com.matra.meals.LlmMealGenerationResponse;
import com.matra.meals.LlmMealOption;
import com.matra.meals.MealGenerationService;
import com.matra.meals.MealIngredientLine;
import com.matra.profile.ActivityLevel;
import com.matra.profile.DietaryPreference;
import com.matra.profile.Gender;
import com.matra.profile.UpsertProfileRequest;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MealGenerationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IngredientCatalogRepository ingredientCatalogRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    @MockitoBean
    private AiProviderRouter aiProviderRouter;

    private String registerAndGetToken(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("token").asText();
    }

    private void upsertVeganProfile(String token) throws Exception {
        UpsertProfileRequest profileReq = new UpsertProfileRequest(
                new BigDecimal("72.0"),
                new BigDecimal("176.0"),
                27,
                Gender.MALE,
                ActivityLevel.MODERATE,
                new BigDecimal("68.0"),
                12,
                DietaryPreference.VEGAN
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

    private void addBatch(String token, IngredientCatalog ingredient, BigDecimal grams, StorageLocation location, LocalDate expiry) throws Exception {
        AddInventoryBatchRequest batchReq = new AddInventoryBatchRequest(
                ingredient.getId(),
                grams,
                location,
                LocalDate.now().minusDays(1),
                expiry
        );
        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(batchReq)))
                .andExpect(status().isCreated());
    }

    @Test
    void generateMealsBuildsGroundedPromptComputesDeterministicMacrosAndCachesSessionInRedis() throws Exception {
        String token = registerAndGetToken("meals-gen@matra.app");
        upsertVeganProfile(token);

        IngredientCatalog spinach = findCatalogIngredient("Spinach (Palak)");
        IngredientCatalog tofu = findCatalogIngredient("Tofu");
        IngredientCatalog brownRice = findCatalogIngredient("Brown Rice (Raw/Dry)");

        // Spinach expires within 48 hours; Tofu and Brown Rice have longer shelf lives
        addBatch(token, spinach, new BigDecimal("200.00"), StorageLocation.FRIDGE, LocalDate.now().plusDays(1));
        addBatch(token, tofu, new BigDecimal("400.00"), StorageLocation.FRIDGE, LocalDate.now().plusDays(5));
        addBatch(token, brownRice, new BigDecimal("1000.00"), StorageLocation.PANTRY, LocalDate.now().plusDays(60));

        LlmMealGenerationResponse mockedLlmResponse = new LlmMealGenerationResponse(List.of(
                new LlmMealOption(
                        "Palak Tofu Brown Rice Bowl",
                        20,
                        List.of(
                                new MealIngredientLine(spinach.getId(), spinach.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "RAW"),
                                new MealIngredientLine(tofu.getId(), tofu.getCanonicalName(), new BigDecimal("200.00"), new BigDecimal("200.00"), "RAW"),
                                new MealIngredientLine(brownRice.getId(), brownRice.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("280.00"), "COOKED")
                        ),
                        List.of(new CookingFatStep("Olive Oil", new BigDecimal("10.00"))),
                        List.of("Cook brown rice", "Saute spinach and tofu in olive oil with cumin and turmeric")
                ),
                new LlmMealOption(
                        "Garlic Spinach Tofu Stir-Fry",
                        15,
                        List.of(
                                new MealIngredientLine(spinach.getId(), spinach.getCanonicalName(), new BigDecimal("150.00"), new BigDecimal("150.00"), "RAW"),
                                new MealIngredientLine(tofu.getId(), tofu.getCanonicalName(), new BigDecimal("150.00"), new BigDecimal("150.00"), "RAW")
                        ),
                        List.of(new CookingFatStep("Sesame Oil", new BigDecimal("5.00"))),
                        List.of("Sear tofu cubes", "Toss in spinach and spices")
                ),
                new LlmMealOption(
                        "Crispy Tofu & Herbed Brown Rice",
                        25,
                        List.of(
                                new MealIngredientLine(tofu.getId(), tofu.getCanonicalName(), new BigDecimal("180.00"), new BigDecimal("180.00"), "RAW"),
                                new MealIngredientLine(brownRice.getId(), brownRice.getCanonicalName(), new BigDecimal("80.00"), new BigDecimal("224.00"), "COOKED")
                        ),
                        List.of(),
                        List.of("Steam brown rice", "Pan-sear tofu with dried oregano")
                )
        ));

        when(aiProviderRouter.callStructured(any(), any(), eq(LlmMealGenerationResponse.class)))
                .thenReturn(mockedLlmResponse);

        String requestBody = """
                {
                  "mealSlot": "Dinner",
                  "prioritizeExpiring": true
                }
                """;

        MvcResult result = mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").isNotEmpty())
                .andExpect(jsonPath("$.mealSlot").value("DINNER"))
                .andExpect(jsonPath("$.prioritizeExpiring").value(true))
                .andExpect(jsonPath("$.dietaryPreference").value("VEGAN"))
                .andExpect(jsonPath("$.remainingBudget.calories").isNumber())
                .andExpect(jsonPath("$.options", hasSize(3)))
                // Option 1 deterministic macro math:
                // Spinach 100g: 23 kcal, 2.90 P, 3.60 C, 0.40 F
                // Tofu 200g: 288 kcal, 31.60 P, 5.60 C, 17.40 F
                // Brown Rice 100g: 362 kcal, 7.50 P, 76.20 C, 2.70 F
                // Olive Oil 10g: 90 kcal, 0 P, 0 C, 10.00 F
                // Total = 763 kcal, 42.00 P, 85.40 C, 30.50 F
                .andExpect(jsonPath("$.options[0].optionIndex").value(1))
                .andExpect(jsonPath("$.options[0].title").value("Palak Tofu Brown Rice Bowl"))
                .andExpect(jsonPath("$.options[0].macros.calories").value(763))
                .andExpect(jsonPath("$.options[0].macros.proteinG").value(42.00))
                .andExpect(jsonPath("$.options[0].macros.carbsG").value(85.40))
                .andExpect(jsonPath("$.options[0].macros.fatsG").value(30.50))
                .andExpect(jsonPath("$.options[0].usesExpiringItems").value(true))
                .andExpect(jsonPath("$.options[0].expiringIngredientsUsed[0]").value("Spinach (Palak)"))
                .andExpect(jsonPath("$.options[2].usesExpiringItems").value(false))
                .andReturn();

        ArgumentCaptor<String> systemPromptCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> userPromptCaptor = ArgumentCaptor.forClass(String.class);
        verify(aiProviderRouter).callStructured(systemPromptCaptor.capture(), userPromptCaptor.capture(), eq(LlmMealGenerationResponse.class));

        String systemPrompt = systemPromptCaptor.getValue();
        String userPrompt = userPromptCaptor.getValue();

        assertThat(systemPrompt).contains("VEGAN");
        assertThat(systemPrompt).contains("EXPIRY PRIORITIZATION (ENABLED)");

        assertThat(userPrompt).contains("Meal Slot: DINNER");
        assertThat(userPrompt).contains("Dietary Preference: VEGAN");
        assertThat(userPrompt).contains(spinach.getId().toString());
        assertThat(userPrompt).contains(tofu.getId().toString());
        assertThat(userPrompt).contains(brownRice.getId().toString());
        assertThat(userPrompt).contains("Spinach (Palak)").contains("[EXPIRING <=48H]");

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String sessionId = json.get("sessionId").asText();
        String redisKey = MealGenerationService.SESSION_KEY_PREFIX + sessionId;

        String cachedPayload = stringRedisTemplate.opsForValue().get(redisKey);
        assertThat(cachedPayload).isNotBlank();
        assertThat(cachedPayload).contains("Palak Tofu Brown Rice Bowl");

        Long ttlSeconds = stringRedisTemplate.getExpire(redisKey, TimeUnit.SECONDS);
        assertThat(ttlSeconds).isNotNull().isGreaterThan(0L).isLessThanOrEqualTo(1800L);

        stringRedisTemplate.delete(redisKey);
    }

    @Test
    void generateMealsRejectsUnauthenticatedAndEmptyInventoryRequests() throws Exception {
        mockMvc.perform(post("/api/v1/meals/generate")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "mealSlot": "LUNCH" }
                                """))
                .andExpect(status().isUnauthorized());

        String token = registerAndGetToken("meals-empty@matra.app");
        upsertVeganProfile(token);

        mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "mealSlot": "LUNCH" }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Add at least one active ingredient to your inventory before generating meals"));

        verifyNoInteractions(aiProviderRouter);
    }

    @Test
    void activeSessionRecoveryLifecycleAfterGenerateAndDelete() throws Exception {
        String token = registerAndGetToken("meals-active@matra.app");
        upsertVeganProfile(token);

        // No active session initially -> 204 No Content
        mockMvc.perform(get("/api/v1/meals/sessions/active")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        IngredientCatalog tofu = findCatalogIngredient("Tofu");
        IngredientCatalog brownRice = findCatalogIngredient("Brown Rice (Raw/Dry)");
        addBatch(token, tofu, new BigDecimal("400.00"), StorageLocation.FRIDGE, LocalDate.now().plusDays(5));
        addBatch(token, brownRice, new BigDecimal("1000.00"), StorageLocation.PANTRY, LocalDate.now().plusDays(60));

        LlmMealGenerationResponse mockedLlmResponse = new LlmMealGenerationResponse(List.of(
                new LlmMealOption(
                        "Tofu Rice Bowl",
                        15,
                        List.of(
                                new MealIngredientLine(tofu.getId(), tofu.getCanonicalName(), new BigDecimal("200.00"), new BigDecimal("200.00"), "RAW"),
                                new MealIngredientLine(brownRice.getId(), brownRice.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("250.00"), "COOKED")
                        ),
                        List.of(),
                        List.of("Cook rice", "Pan-sear tofu")
                ),
                new LlmMealOption(
                        "Tofu Stir Fry",
                        15,
                        List.of(new MealIngredientLine(tofu.getId(), tofu.getCanonicalName(), new BigDecimal("200.00"), new BigDecimal("200.00"), "RAW")),
                        List.of(),
                        List.of("Stir fry tofu")
                ),
                new LlmMealOption(
                        "Brown Rice Pilaf",
                        20,
                        List.of(new MealIngredientLine(brownRice.getId(), brownRice.getCanonicalName(), new BigDecimal("120.00"), new BigDecimal("300.00"), "COOKED")),
                        List.of(),
                        List.of("Simmer rice")
                )
        ));

        when(aiProviderRouter.callStructured(any(), any(), eq(LlmMealGenerationResponse.class)))
                .thenReturn(mockedLlmResponse);

        MvcResult generateResult = mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "mealSlot": "LUNCH", "prioritizeExpiring": false }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode generatedJson = objectMapper.readTree(generateResult.getResponse().getContentAsString());
        String sessionId = generatedJson.get("sessionId").asText();

        // Active session recovery -> 200 OK with matching payload
        mockMvc.perform(get("/api/v1/meals/sessions/active")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sessionId").value(sessionId))
                .andExpect(jsonPath("$.mealSlot").value("LUNCH"))
                .andExpect(jsonPath("$.options", hasSize(3)))
                .andExpect(jsonPath("$.options[0].title").value("Tofu Rice Bowl"));

        // Clear active session -> 204 No Content
        mockMvc.perform(delete("/api/v1/meals/sessions/active")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        // Subsequent GET -> 204 No Content and session key deleted from Redis
        mockMvc.perform(get("/api/v1/meals/sessions/active")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isNoContent());

        assertThat(stringRedisTemplate.opsForValue().get(MealGenerationService.SESSION_KEY_PREFIX + sessionId)).isNull();
    }
}
