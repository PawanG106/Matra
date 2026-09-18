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
import com.matra.meals.LlmRescueSideDishResponse;
import com.matra.meals.MealGenerationService;
import com.matra.meals.MealIngredientLine;
import com.matra.meals.MealSessionPayload;
import com.matra.meals.RescueCheckRequest;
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
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class LeftoverProteinRescueIntegrationTest {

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

    private UUID generateMealSession(String token, LlmMealGenerationResponse mockedMeals) throws Exception {
        when(aiProviderRouter.callStructured(any(), any(), eq(LlmMealGenerationResponse.class)))
                .thenReturn(mockedMeals);

        MvcResult result = mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "mealSlot": "DINNER", "prioritizeExpiring": true }
                                """))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return UUID.fromString(json.get("sessionId").asText());
    }

    @Test
    void rescueTriggersForSmallHighProteinPerishableRemnantClampsHallucinationAndUpdatesRedisSession() throws Exception {
        String token = registerAndGetToken("rescue-trigger@matra.app");
        upsertVegProfile(token);

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog brownRice = findCatalogIngredient("Brown Rice (Raw/Dry)");

        // 150g Paneer in stock; meal uses 115g -> leaves 35g (< 60g high-protein perishable)
        addBatch(token, paneer, new BigDecimal("150.00"), StorageLocation.FRIDGE, LocalDate.now().plusDays(3));
        addBatch(token, brownRice, new BigDecimal("500.00"), StorageLocation.PANTRY, LocalDate.now().plusDays(30));

        LlmMealGenerationResponse mockedMeals = new LlmMealGenerationResponse(List.of(
                new LlmMealOption(
                        "Paneer Brown Rice Bowl",
                        20,
                        List.of(
                                new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("115.00"), new BigDecimal("115.00"), "RAW"),
                                new MealIngredientLine(brownRice.getId(), brownRice.getCanonicalName(), new BigDecimal("80.00"), new BigDecimal("224.00"), "COOKED")
                        ),
                        List.of(),
                        List.of("Cook brown rice", "Sear paneer cubes with spices")
                )
        ));

        UUID sessionId = generateMealSession(token, mockedMeals);
        String redisKey = MealGenerationService.SESSION_KEY_PREFIX + sessionId;

        try {
            // LLM hallucinates 90g Paneer (exceeding 35g remnant) and tries to sneak in Brown Rice
            LlmRescueSideDishResponse mockedRescue = new LlmRescueSideDishResponse(
                    "Spiced Tawa Paneer Bites",
                    8,
                    List.of(
                            new MealIngredientLine(paneer.getId(), "Hallucinated Paneer", new BigDecimal("90.00"), new BigDecimal("90.00"), "RAW"),
                            new MealIngredientLine(brownRice.getId(), brownRice.getCanonicalName(), new BigDecimal("50.00"), new BigDecimal("50.00"), "RAW")
                    ),
                    List.of(new CookingFatStep("Ghee", new BigDecimal("3.00"))),
                    List.of("Toss 35g paneer cubes in melted ghee with chaat masala and black pepper")
            );
            when(aiProviderRouter.callStructured(any(), any(), eq(LlmRescueSideDishResponse.class)))
                    .thenReturn(mockedRescue);

            BigDecimal expectedLeftover = new BigDecimal("35.00");
            BigDecimal factor = expectedLeftover.divide(new BigDecimal("100"), 6, RoundingMode.HALF_UP);
            int expectedCalories = paneer.getCaloriesPer100g().multiply(factor)
                    .add(new BigDecimal("27.00"))
                    .setScale(0, RoundingMode.HALF_UP)
                    .intValue();
            BigDecimal expectedProtein = paneer.getProteinPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP);
            BigDecimal expectedCarbs = paneer.getCarbsPer100g().multiply(factor).setScale(2, RoundingMode.HALF_UP);
            BigDecimal expectedFats = paneer.getFatsPer100g().multiply(factor)
                    .add(new BigDecimal("3.00"))
                    .setScale(2, RoundingMode.HALF_UP);

            mockMvc.perform(post("/api/v1/meals/{sessionId}/rescue-check", sessionId)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new RescueCheckRequest(1))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sessionId").value(sessionId.toString()))
                    .andExpect(jsonPath("$.selectedOptionIndex").value(1))
                    .andExpect(jsonPath("$.rescueTriggered").value(true))
                    .andExpect(jsonPath("$.leftoverIngredientName").value("Paneer"))
                    .andExpect(jsonPath("$.leftoverGrams").value(35.00))
                    .andExpect(jsonPath("$.sideDish.title").value("Spiced Tawa Paneer Bites"))
                    .andExpect(jsonPath("$.sideDish.prepTimeMinutes").value(8))
                    .andExpect(jsonPath("$.sideDish.macros.calories").value(expectedCalories))
                    .andExpect(jsonPath("$.sideDish.macros.proteinG").value(expectedProtein.doubleValue()))
                    .andExpect(jsonPath("$.sideDish.macros.carbsG").value(expectedCarbs.doubleValue()))
                    .andExpect(jsonPath("$.sideDish.macros.fatsG").value(expectedFats.doubleValue()))
                    .andExpect(jsonPath("$.sideDish.ingredients", hasSize(1)))
                    .andExpect(jsonPath("$.sideDish.ingredients[0].name").value("Paneer"))
                    .andExpect(jsonPath("$.sideDish.ingredients[0].storedGramsToDeduct").value(35.00))
                    .andExpect(jsonPath("$.sideDish.ingredients[0].weighingInstruction").value("WEIGH_RAW_DRY"));

            ArgumentCaptor<String> sysCaptor = ArgumentCaptor.forClass(String.class);
            ArgumentCaptor<String> userCaptor = ArgumentCaptor.forClass(String.class);
            verify(aiProviderRouter).callStructured(sysCaptor.capture(), userCaptor.capture(), eq(LlmRescueSideDishResponse.class));
            assertThat(sysCaptor.getValue()).contains("VEG");
            assertThat(userCaptor.getValue()).contains("Paneer").contains("35.00");

            String cachedJson = stringRedisTemplate.opsForValue().get(redisKey);
            assertThat(cachedJson).isNotBlank();
            MealSessionPayload sessionPayload = objectMapper.readValue(cachedJson, MealSessionPayload.class);
            assertThat(sessionPayload.selectedOptionIndex()).isEqualTo(1);
            assertThat(sessionPayload.rescueSideDish()).isNotNull();
            assertThat(sessionPayload.rescueSideDish().title()).isEqualTo("Spiced Tawa Paneer Bites");
            assertThat(sessionPayload.rescueSideDish().macros().calories()).isEqualTo(expectedCalories);
        } finally {
            stringRedisTemplate.delete(redisKey);
        }
    }

    @Test
    void rescueSkipsNonPerishableSmallRemnantsAndLargePerishableRemnantsWithoutCallingLlm() throws Exception {
        String token = registerAndGetToken("rescue-skip@matra.app");
        upsertVegProfile(token);

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog oats = findCatalogIngredient("Rolled Oats (Dry)");
        IngredientCatalog onion = findCatalogIngredient("Onion");

        // 200g Paneer -> meal uses 100g -> leaves 100g (>= 60g)
        // 30g Oats (< 60g, but non-perishable / not high-protein perishable)
        // 40g Onion (< 60g, but low-protein)
        addBatch(token, paneer, new BigDecimal("200.00"), StorageLocation.FRIDGE, LocalDate.now().plusDays(4));
        addBatch(token, oats, new BigDecimal("30.00"), StorageLocation.PANTRY, LocalDate.now().plusDays(60));
        addBatch(token, onion, new BigDecimal("40.00"), StorageLocation.PANTRY, LocalDate.now().plusDays(10));

        LlmMealGenerationResponse mockedMeals = new LlmMealGenerationResponse(List.of(
                new LlmMealOption(
                        "Paneer Scramble",
                        15,
                        List.of(
                                new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "RAW")
                        ),
                        List.of(),
                        List.of("Scramble paneer with spices")
                )
        ));

        UUID sessionId = generateMealSession(token, mockedMeals);
        String redisKey = MealGenerationService.SESSION_KEY_PREFIX + sessionId;
        clearInvocations(aiProviderRouter);

        try {
            mockMvc.perform(post("/api/v1/meals/{sessionId}/rescue-check", sessionId)
                            .header("Authorization", "Bearer " + token)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new RescueCheckRequest(1))))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.sessionId").value(sessionId.toString()))
                    .andExpect(jsonPath("$.selectedOptionIndex").value(1))
                    .andExpect(jsonPath("$.rescueTriggered").value(false))
                    .andExpect(jsonPath("$.leftoverIngredientName").value(nullValue()))
                    .andExpect(jsonPath("$.leftoverGrams").value(nullValue()))
                    .andExpect(jsonPath("$.sideDish").value(nullValue()));

            verifyNoMoreInteractions(aiProviderRouter);

            MealSessionPayload updated = objectMapper.readValue(
                    stringRedisTemplate.opsForValue().get(redisKey),
                    MealSessionPayload.class
            );
            assertThat(updated.selectedOptionIndex()).isEqualTo(1);
            assertThat(updated.rescueSideDish()).isNull();
        } finally {
            stringRedisTemplate.delete(redisKey);
        }
    }

    @Test
    void rescueCheckReturns404ForMissingSession403ForAnotherUserAnd400ForInvalidOption() throws Exception {
        String ownerToken = registerAndGetToken("rescue-owner@matra.app");
        String otherToken = registerAndGetToken("rescue-other@matra.app");
        upsertVegProfile(ownerToken);

        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        addBatch(ownerToken, paneer, new BigDecimal("200.00"), StorageLocation.FRIDGE, LocalDate.now().plusDays(4));

        LlmMealGenerationResponse mockedMeals = new LlmMealGenerationResponse(List.of(
                new LlmMealOption(
                        "Simple Paneer",
                        10,
                        List.of(new MealIngredientLine(paneer.getId(), paneer.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "RAW")),
                        List.of(),
                        List.of("Cook paneer")
                )
        ));

        UUID sessionId = generateMealSession(ownerToken, mockedMeals);
        String redisKey = MealGenerationService.SESSION_KEY_PREFIX + sessionId;

        try {
            // 404 for unknown/expired session
            mockMvc.perform(post("/api/v1/meals/{sessionId}/rescue-check", UUID.randomUUID())
                            .header("Authorization", "Bearer " + ownerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new RescueCheckRequest(1))))
                    .andExpect(status().isNotFound());

            // 403 for another user
            mockMvc.perform(post("/api/v1/meals/{sessionId}/rescue-check", sessionId)
                            .header("Authorization", "Bearer " + otherToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new RescueCheckRequest(1))))
                    .andExpect(status().isForbidden());

            // 400 for invalid option index
            mockMvc.perform(post("/api/v1/meals/{sessionId}/rescue-check", sessionId)
                            .header("Authorization", "Bearer " + ownerToken)
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(objectMapper.writeValueAsString(new RescueCheckRequest(99))))
                    .andExpect(status().isBadRequest());
        } finally {
            stringRedisTemplate.delete(redisKey);
        }
    }
}
