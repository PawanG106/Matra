package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.ai.AiProviderRouter;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.grocery.AiGroceryGenerationResponse;
import com.matra.inventory.AddInventoryBatchRequest;
import com.matra.meals.CookingFatStep;
import com.matra.meals.LlmMealGenerationResponse;
import com.matra.meals.LlmMealOption;
import com.matra.meals.MealIngredientLine;
import com.matra.meals.MealSlot;
import com.matra.profile.ActivityLevel;
import com.matra.profile.DietaryPreference;
import com.matra.profile.Gender;
import com.matra.profile.UpsertProfileRequest;
import com.matra.ratelimit.RateLimitService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "DB_URL=jdbc:postgresql://localhost:5433/matra",
        "DB_USERNAME=matra",
        "DB_PASSWORD=matra_dev_password",
        "REDIS_HOST=localhost",
        "REDIS_PORT=6380",
        "JWT_SECRET=matra-prod-test-jwt-secret-change-in-production-32chars",
        "CORS_ALLOWED_ORIGINS=http://localhost:5173"
})
@ActiveProfiles("prod")
@AutoConfigureMockMvc
@Transactional
class ProdRateLimitIntegrationTest {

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

    private final List<String> redisKeysToCleanup = new ArrayList<>();

    @AfterEach
    void cleanupRedisKeys() {
        if (!redisKeysToCleanup.isEmpty()) {
            stringRedisTemplate.delete(redisKeysToCleanup);
            redisKeysToCleanup.clear();
        }
    }

    private record AuthSession(UUID userId, String token) {
    }

    private AuthSession registerUserWithProfile(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = json.get("token").asText();
        UUID userId = UUID.fromString(json.get("user").get("id").asText());

        redisKeysToCleanup.add(RateLimitService.groceryKey(userId));
        for (MealSlot slot : MealSlot.values()) {
            redisKeysToCleanup.add(RateLimitService.mealKey(userId, slot));
        }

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

        return new AuthSession(userId, token);
    }

    private IngredientCatalog findCatalogIngredient(String canonicalName) {
        return ingredientCatalogRepository.findAll().stream()
                .filter(i -> i.getCanonicalName().equals(canonicalName))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing seeded ingredient: " + canonicalName));
    }

    @Test
    void prodProfileCapsMealGenerationToOnePerSlotPerDay() throws Exception {
        AuthSession session = registerUserWithProfile("prod-meal-limit@matra.app");

        IngredientCatalog spinach = findCatalogIngredient("Spinach (Palak)");
        IngredientCatalog tofu = findCatalogIngredient("Tofu");

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                spinach.getId(),
                                new BigDecimal("300.00"),
                                StorageLocation.FRIDGE,
                                LocalDate.now().minusDays(1),
                                LocalDate.now().plusDays(3)
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                tofu.getId(),
                                new BigDecimal("500.00"),
                                StorageLocation.FRIDGE,
                                LocalDate.now().minusDays(1),
                                LocalDate.now().plusDays(5)
                        ))))
                .andExpect(status().isCreated());

        LlmMealGenerationResponse mockedLlmResponse = new LlmMealGenerationResponse(List.of(
                new LlmMealOption(
                        "Palak Tofu Scramble",
                        15,
                        List.of(
                                new MealIngredientLine(spinach.getId(), spinach.getCanonicalName(), new BigDecimal("100.00"), new BigDecimal("100.00"), "RAW"),
                                new MealIngredientLine(tofu.getId(), tofu.getCanonicalName(), new BigDecimal("200.00"), new BigDecimal("200.00"), "RAW")
                        ),
                        List.of(new CookingFatStep("Olive Oil", new BigDecimal("5.00"))),
                        List.of("Saute spinach and crumbled tofu")
                )
        ));

        when(aiProviderRouter.callStructured(any(), any(), eq(LlmMealGenerationResponse.class)))
                .thenReturn(mockedLlmResponse);

        // 1st BREAKFAST -> allowed
        mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mealSlot\":\"BREAKFAST\",\"prioritizeExpiring\":true}"))
                .andExpect(status().isOk());

        // 1st DINNER on same day -> allowed
        mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mealSlot\":\"DINNER\",\"prioritizeExpiring\":false}"))
                .andExpect(status().isOk());

        // 2nd BREAKFAST on same day -> 429 Too Many Requests
        mockMvc.perform(post("/api/v1/meals/generate")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mealSlot\":\"BREAKFAST\",\"prioritizeExpiring\":false}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.message").value(containsString("Breakfast")));
    }

    @Test
    void prodProfileCapsAiGroceryGenerationToThreePerDay() throws Exception {
        AuthSession session = registerUserWithProfile("prod-grocery-limit@matra.app");

        when(aiProviderRouter.callStructured(any(), any(), eq(AiGroceryGenerationResponse.class)))
                .thenReturn(new AiGroceryGenerationResponse(List.of(
                        new AiGroceryGenerationResponse.AiGroceryItem("Moong Dal", new BigDecimal("1000.00"), "Protein staple")
                )));

        // Starts with 3 remaining generations
        mockMvc.perform(get("/api/v1/grocery")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingGenerations").value(3));

        // Calls 1, 2, 3 succeed and decrement remainingGenerations
        for (int remaining = 2; remaining >= 0; remaining--) {
            mockMvc.perform(post("/api/v1/grocery/generate-ai")
                            .header("Authorization", "Bearer " + session.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.remainingGenerations").value(remaining));
        }

        // 4th call -> 429 Too Many Requests
        mockMvc.perform(post("/api/v1/grocery/generate-ai")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value(429))
                .andExpect(jsonPath("$.message").value(containsString("3 AI grocery lists per day")));
    }
}
