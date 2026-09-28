package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.ai.AiProviderRouter;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.grocery.AddGroceryItemsRequest;
import com.matra.grocery.GrocerySource;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.greaterThan;
import static org.hamcrest.Matchers.greaterThanOrEqualTo;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class MealVerificationAndShortfallIntegrationTest {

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
                new BigDecimal("75.0"),
                new BigDecimal("178.0"),
                28,
                Gender.MALE,
                ActivityLevel.MODERATE,
                new BigDecimal("70.0"),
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
    void verifierClampsOverStockDropsUnknownIngredientsRecomputesMacrosAndAddsDryCookedGuidance() throws Exception {
        String token = registerAndGetToken("verify-clamp@matra.app");
        upsertVeganProfile(token);

        IngredientCatalog dryRajma = findCatalogIngredient("Dry Rajma");
        IngredientCatalog spinach = findCatalogIngredient("Spinach (Palak)");
        UUID hallucinatedId = UUID.randomUUID();

        // Only 80g of Dry Rajma and 100g of Spinach in active stock
        addBatch(token, dryRajma, new BigDecimal("80.00"), StorageLocation.PANTRY, LocalDate.now().plusDays(30));
        addBatch(token, spinach, new BigDecimal("100.00"), StorageLocation.FRIDGE, LocalDate.now().plusDays(1));

        // LLM hallucinates:
        // - 250g Dry Rajma (exceeds 80g stock -> clamped to 80g, dryToCookedFactor=2.50 -> expectedCookedGrams=200)
        // - Spinach with wrong name & 50g -> canonicalName enforced, expectedCookedGrams=null
        // - Unknown ingredientId -> dropped
        // - Zero/negative grams -> dropped
        // - Olive Oil 5g untracked fat -> +45 kcal, +5.00g fats
        LlmMealGenerationResponse mockedLlm = new LlmMealGenerationResponse(List.of(
                new LlmMealOption(
                        "Rajma Spinach Bowl",
                        25,
                        List.of(
                                new MealIngredientLine(dryRajma.getId(), "Hallucinated Kidney Beans", new BigDecimal("250.00"), new BigDecimal("625.00"), "COOKED"),
                                new MealIngredientLine(spinach.getId(), "Fake Spinach", new BigDecimal("50.00"), new BigDecimal("50.00"), "RAW"),
                                new MealIngredientLine(hallucinatedId, "Unicorn Protein", new BigDecimal("100.00"), new BigDecimal("100.00"), "RAW"),
                                new MealIngredientLine(spinach.getId(), "Spinach", new BigDecimal("0.00"), new BigDecimal("0.00"), "RAW")
                        ),
                        List.of(new CookingFatStep("Olive Oil", new BigDecimal("5.00"))),
                        List.of("Soak and boil rajma", "Saute spinach in olive oil")
                )
        ));

        when(aiProviderRouter.callStructured(any(), any(), eq(LlmMealGenerationResponse.class)))
                .thenReturn(mockedLlm);

        MvcResult result = mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "mealSlot": "LUNCH", "prioritizeExpiring": true }
                                """))
                .andExpect(status().isOk())
                // Dry Rajma 80g: 266.40 kcal, 18.88 P, 48.00 C, 0.64 F
                // Spinach 50g:    11.50 kcal,  1.45 P,  1.80 C, 0.20 F
                // Olive Oil 5g:   45.00 kcal,  0.00 P,  0.00 C, 5.00 F
                // Total: 323 kcal, 20.33 P, 49.80 C, 5.84 F
                .andExpect(jsonPath("$.options[0].macros.calories").value(323))
                .andExpect(jsonPath("$.options[0].macros.proteinG").value(20.33))
                .andExpect(jsonPath("$.options[0].macros.carbsG").value(49.80))
                .andExpect(jsonPath("$.options[0].macros.fatsG").value(5.84))
                .andExpect(jsonPath("$.options[0].ingredients", hasSize(2)))
                .andExpect(jsonPath("$.options[0].ingredients[0].ingredientId").value(dryRajma.getId().toString()))
                .andExpect(jsonPath("$.options[0].ingredients[0].name").value("Dry Rajma"))
                .andExpect(jsonPath("$.options[0].ingredients[0].storedGramsToDeduct").value(80.00))
                .andExpect(jsonPath("$.options[0].ingredients[0].displayGramsToWeigh").value(200))
                .andExpect(jsonPath("$.options[0].ingredients[0].weighingMode").value("WEIGH_AFTER_SOAK_BOIL"))
                .andExpect(jsonPath("$.options[0].ingredients[0].weighingInstruction").value("WEIGH_AFTER_SOAK_BOIL"))
                .andExpect(jsonPath("$.options[0].ingredients[0].expectedCookedGrams").value(200))
                .andExpect(jsonPath("$.options[0].ingredients[1].ingredientId").value(spinach.getId().toString()))
                .andExpect(jsonPath("$.options[0].ingredients[1].name").value("Spinach (Palak)"))
                .andExpect(jsonPath("$.options[0].ingredients[1].weighingInstruction").value("WEIGH_RAW_DRY"))
                .andExpect(jsonPath("$.options[0].ingredients[1].expectedCookedGrams").value(nullValue()))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        stringRedisTemplate.delete(MealGenerationService.SESSION_KEY_PREFIX + json.get("sessionId").asText());
    }

    @Test
    void lowProteinInventoryTriggersShortfallAndDietaryLockedProteinStaples() throws Exception {
        String token = registerAndGetToken("shortfall-vegan@matra.app");
        upsertVeganProfile(token);

        IngredientCatalog spinach = findCatalogIngredient("Spinach (Palak)");
        addBatch(token, spinach, new BigDecimal("200.00"), StorageLocation.FRIDGE, LocalDate.now().plusDays(2));

        LlmMealGenerationResponse lowProteinLlm = new LlmMealGenerationResponse(List.of(
                new LlmMealOption(
                        "Simple Sauteed Spinach",
                        10,
                        List.of(new MealIngredientLine(spinach.getId(), spinach.getCanonicalName(), new BigDecimal("150.00"), new BigDecimal("150.00"), "RAW")),
                        List.of(new CookingFatStep("Olive Oil", new BigDecimal("5.00"))),
                        List.of("Saute spinach in olive oil")
                )
        ));

        when(aiProviderRouter.callStructured(any(), any(), eq(LlmMealGenerationResponse.class)))
                .thenReturn(lowProteinLlm);

        MvcResult result = mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "mealSlot": "DINNER" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shortfallProteinG", greaterThan(0.0)))
                .andExpect(jsonPath("$.shortfallCalories", greaterThanOrEqualTo(0)))
                .andExpect(jsonPath("$.recommendedProteinStaples").isArray())
                .andExpect(jsonPath("$.recommendedProteinStaples", hasSize(greaterThan(0))))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        stringRedisTemplate.delete(MealGenerationService.SESSION_KEY_PREFIX + json.get("sessionId").asText());

        List<String> stapleNames = json.findValuesAsText("canonicalName");
        List<String> stapleDietaryTags = json.findValuesAsText("dietaryTag");
        assertThat(stapleNames).doesNotContain("Paneer", "Chicken Breast (Raw)", "Whole Eggs", "Greek Yogurt");
        assertThat(stapleDietaryTags).allMatch(tag -> tag.equals("VEGAN"));
    }

    @Test
    void groceryEndpointsPersistMacroGapSuggestionsAndEnforceDietaryLock() throws Exception {
        String token = registerAndGetToken("grocery-test@matra.app");
        upsertVeganProfile(token);

        IngredientCatalog tofu = findCatalogIngredient("Tofu");
        IngredientCatalog paneer = findCatalogIngredient("Paneer");

        AddGroceryItemsRequest validReq = new AddGroceryItemsRequest(List.of(
                new AddGroceryItemsRequest.GroceryItemInput(
                        tofu.getId(),
                        tofu.getCanonicalName(),
                        new BigDecimal("200.00"),
                        GrocerySource.MACRO_GAP_SUGGESTION
                )
        ));

        mockMvc.perform(post("/api/v1/grocery")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(validReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].ingredientId").value(tofu.getId().toString()))
                .andExpect(jsonPath("$[0].itemName").value("Tofu"))
                .andExpect(jsonPath("$[0].suggestedGrams").value(200.00))
                .andExpect(jsonPath("$[0].source").value("MACRO_GAP_SUGGESTION"))
                .andExpect(jsonPath("$[0].dietaryTag").value("VEGAN"))
                .andExpect(jsonPath("$[0].isPurchased").value(false));

        mockMvc.perform(get("/api/v1/grocery")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.macroGapSuggestion", hasSize(1)))
                .andExpect(jsonPath("$.macroGapSuggestion[0].itemName").value("Tofu"))
                .andExpect(jsonPath("$.macroGapSuggestion[0].source").value("MACRO_GAP_SUGGESTION"))
                .andExpect(jsonPath("$.totalCount").value(1))
                .andExpect(jsonPath("$.purchasedCount").value(0));

        // VEGAN user attempting to add VEG (dairy) Paneer should be rejected with 422
        AddGroceryItemsRequest invalidDietaryReq = new AddGroceryItemsRequest(List.of(
                new AddGroceryItemsRequest.GroceryItemInput(
                        paneer.getId(),
                        paneer.getCanonicalName(),
                        new BigDecimal("200.00"),
                        null
                )
        ));

        mockMvc.perform(post("/api/v1/grocery")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidDietaryReq)))
                .andExpect(status().isUnprocessableEntity());
    }
}
