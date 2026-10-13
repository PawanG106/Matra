package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.ai.AiProviderRouter;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.grocery.AddGroceryItemsRequest;
import com.matra.grocery.AiGroceryGenerationResponse;
import com.matra.grocery.GroceryItemRepository;
import com.matra.grocery.GrocerySource;
import com.matra.inventory.AddInventoryBatchRequest;
import com.matra.profile.ActivityLevel;
import com.matra.profile.DietaryPreference;
import com.matra.profile.Gender;
import com.matra.profile.UpsertProfileRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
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
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class AiGroceryGenerationIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IngredientCatalogRepository ingredientCatalogRepository;

    @Autowired
    private GroceryItemRepository groceryItemRepository;

    @MockitoBean
    private AiProviderRouter aiProviderRouter;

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
                .filter(i -> i.getCanonicalName().equalsIgnoreCase(canonicalName))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing seeded ingredient: " + canonicalName));
    }

    @Test
    void generateAiGroceryEnforcesDietaryLockDeduplicatesAndIsUnlimitedInDev() throws Exception {
        AuthSession session = registerUser("ai-grocery-vegan@matra.app", DietaryPreference.VEGAN);

        IngredientCatalog tofu = findCatalogIngredient("Tofu");
        IngredientCatalog soyChunks = findCatalogIngredient("Soya Chunks (Dry)");
        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog chickenBreast = findCatalogIngredient("Chicken Breast (Raw)");

        // Add Tofu to active inventory
        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                tofu.getId(),
                                new BigDecimal("400.00"),
                                StorageLocation.FRIDGE,
                                LocalDate.now().minusDays(1),
                                LocalDate.now().plusDays(4)
                        ))))
                .andExpect(status().isCreated());

        // Pre-add Soy Chunks as an unpurchased grocery item to verify deduplication
        mockMvc.perform(post("/api/v1/grocery")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddGroceryItemsRequest(
                                List.of(new AddGroceryItemsRequest.GroceryItemInput(
                                        soyChunks.getId(),
                                        soyChunks.getCanonicalName(),
                                        new BigDecimal("500.00"),
                                        GrocerySource.MANUAL_BASIC
                                ))
                        ))))
                .andExpect(status().isCreated());

        // Mock AI response with:
        // - Soy Chunks (duplicate of unpurchased item -> must be deduplicated)
        // - Paneer (VEG dairy -> must be rejected for VEGAN)
        // - Chicken Breast (NON_VEG -> must be rejected for VEGAN)
        // - Moong Dal (VEGAN -> allowed & saved)
        // - Nutritional Yeast (custom VEGAN item -> allowed & saved)
        when(aiProviderRouter.callStructured(any(), any(), eq(AiGroceryGenerationResponse.class)))
                .thenReturn(new AiGroceryGenerationResponse(List.of(
                        new AiGroceryGenerationResponse.AiGroceryItem(soyChunks.getCanonicalName(), new BigDecimal("500.00"), "High protein"),
                        new AiGroceryGenerationResponse.AiGroceryItem(paneer.getCanonicalName(), new BigDecimal("250.00"), "High protein"),
                        new AiGroceryGenerationResponse.AiGroceryItem(chickenBreast.getCanonicalName(), new BigDecimal("500.00"), "High protein"),
                        new AiGroceryGenerationResponse.AiGroceryItem("Moong Dal", new BigDecimal("1000.00"), "Plant protein staple"),
                        new AiGroceryGenerationResponse.AiGroceryItem("Nutritional Yeast", new BigDecimal("200.00"), "Vegan B12 + protein"),
                        new AiGroceryGenerationResponse.AiGroceryItem("nutritional yeast", new BigDecimal("200.00"), "Duplicate in same batch")
                )));

        mockMvc.perform(post("/api/v1/grocery/generate-ai")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.remainingGenerations").value(nullValue()))
                .andExpect(jsonPath("$.manualBasic", hasSize(1)))
                .andExpect(jsonPath("$.macroGapSuggestion", hasSize(2)))
                .andExpect(jsonPath("$.totalCount").value(3));

        assertThat(groceryItemRepository.findAllOrderedForUser(session.userId()))
                .extracting(item -> item.getItemName())
                .containsExactlyInAnyOrder("Soya Chunks (Dry)", "Moong Dal (Dry)", "Nutritional Yeast");

        // Verify dev profile imposes no rate limit (calling 4th time still succeeds)
        for (int i = 0; i < 4; i++) {
            mockMvc.perform(post("/api/v1/grocery/generate-ai")
                            .header("Authorization", "Bearer " + session.token()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.remainingGenerations").value(nullValue()));
        }
    }
}
