package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.ai.AiProviderRouter;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.AiEnrichIngredientRequest;
import com.matra.catalog.AiEnrichedIngredientDto;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.IngredientSearchService;
import com.matra.catalog.StorageLocation;
import com.matra.catalog.StorageState;
import com.matra.grocery.GroceryItem;
import com.matra.grocery.GroceryItemRepository;
import com.matra.grocery.GrocerySource;
import com.matra.inventory.BatchStatus;
import com.matra.inventory.InventoryBatch;
import com.matra.inventory.InventoryBatchRepository;
import com.matra.profile.ActivityLevel;
import com.matra.profile.DietaryPreference;
import com.matra.profile.Gender;
import com.matra.profile.UpsertProfileRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class CatalogEnrichmentIntegrationTest {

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
    private StringRedisTemplate stringRedisTemplate;

    @MockitoBean
    private AiProviderRouter aiProviderRouter;

    private record AuthSession(UUID userId, String token) {
    }

    @BeforeEach
    void setUp() {
        reset(aiProviderRouter);
        cleanupTestIngredients();
        evictSearchCache();
    }

    @AfterEach
    void tearDown() {
        cleanupTestIngredients();
        evictSearchCache();
    }

    private void cleanupTestIngredients() {
        for (String name : List.of("Lettuce", "Lettuce (Iceberg/Romaine)", "Test Macro Clamp", "Chocolate Peanut Butter")) {
            ingredientCatalogRepository.findFirstByCanonicalNameIgnoreCase(name).ifPresent(cat -> {
                List<InventoryBatch> batches = inventoryBatchRepository.findAll().stream()
                        .filter(b -> b.getIngredient().getId().equals(cat.getId()))
                        .toList();
                if (!batches.isEmpty()) {
                    inventoryBatchRepository.deleteAll(batches);
                }
                List<GroceryItem> groceryItems = groceryItemRepository.findAll().stream()
                        .filter(g -> cat.getId().equals(g.getIngredientId()))
                        .toList();
                if (!groceryItems.isEmpty()) {
                    groceryItemRepository.deleteAll(groceryItems);
                }
                ingredientCatalogRepository.delete(cat);
            });
        }
    }

    private void evictSearchCache() {
        Set<String> keys = stringRedisTemplate.keys(IngredientSearchService.CACHE_KEY_PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            stringRedisTemplate.delete(keys);
        }
    }

    private AuthSession registerUserWithProfile(String email, DietaryPreference dietaryPreference) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        String token = json.get("token").asText();
        UUID userId = UUID.fromString(json.get("user").get("id").asText());

        UpsertProfileRequest profileReq = new UpsertProfileRequest(
                new BigDecimal("70.0"),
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

    @Test
    void enrichLettuceCallsAiPersistsToFridgeEvictsCacheAndServesSubsequentSearchFromPostgres() throws Exception {
        AuthSession session = registerUserWithProfile("enrich-lettuce-" + UUID.randomUUID() + "@matra.app", DietaryPreference.VEGAN);

        // Warm Redis cache with an empty search for "Lettuce" first
        mockMvc.perform(get("/api/v1/ingredients/search")
                        .param("q", "Lettuce")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isEmpty());

        assertThat(stringRedisTemplate.hasKey(IngredientSearchService.CACHE_KEY_PREFIX + "VEGAN:lettuce")).isTrue();

        AiEnrichedIngredientDto lettuceAiDto = new AiEnrichedIngredientDto(
                "Lettuce (Iceberg/Romaine)",
                DietaryPreference.VEGAN,
                StorageLocation.FRIDGE,
                StorageState.RAW,
                5,
                false,
                new BigDecimal("1.00"),
                new BigDecimal("15.00"),
                new BigDecimal("1.40"),
                new BigDecimal("2.90"),
                new BigDecimal("0.20")
        );

        when(aiProviderRouter.callStructured(anyString(), anyString(), eq(AiEnrichedIngredientDto.class)))
                .thenReturn(lettuceAiDto);

        mockMvc.perform(post("/api/v1/ingredients/ai-enrich")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiEnrichIngredientRequest("Lettuce"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.canonicalName").value("Lettuce (Iceberg/Romaine)"))
                .andExpect(jsonPath("$.defaultStorageLocation").value("FRIDGE"))
                .andExpect(jsonPath("$.storageState").value("RAW"))
                .andExpect(jsonPath("$.defaultShelfLifeDays").value(5))
                .andExpect(jsonPath("$.shelfLifeDaysByLocation.FRIDGE").value(5))
                .andExpect(jsonPath("$.shelfLifeDaysByLocation.FREEZER").value(90))
                .andExpect(jsonPath("$.shelfLifeDaysByLocation.PANTRY").value(1))
                .andExpect(jsonPath("$.dietaryTag").value("VEGAN"))
                .andExpect(jsonPath("$.per100gMacros.calories").value(15));

        verify(aiProviderRouter, times(1)).callStructured(anyString(), anyString(), eq(AiEnrichedIngredientDto.class));

        // Cache should be evicted so search returns the newly persisted DB row without re-calling AI
        assertThat(stringRedisTemplate.hasKey(IngredientSearchService.CACHE_KEY_PREFIX + "VEGAN:lettuce")).isFalse();

        mockMvc.perform(get("/api/v1/ingredients/search")
                        .param("q", "Lettuce")
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].canonicalName").value("Lettuce (Iceberg/Romaine)"))
                .andExpect(jsonPath("$[0].defaultStorageLocation").value("FRIDGE"))
                .andExpect(jsonPath("$[0].shelfLifeDaysByLocation.FRIDGE").value(5))
                .andExpect(jsonPath("$[0].shelfLifeDaysByLocation.FREEZER").value(90))
                .andExpect(jsonPath("$[0].shelfLifeDaysByLocation.PANTRY").value(1));

        verify(aiProviderRouter, times(1)).callStructured(anyString(), anyString(), eq(AiEnrichedIngredientDto.class));
    }

    @Test
    void enrichExistingSeededIngredientReturns200WithoutCallingAi() throws Exception {
        AuthSession session = registerUserWithProfile("enrich-paneer-" + UUID.randomUUID() + "@matra.app", DietaryPreference.VEG);

        mockMvc.perform(post("/api/v1/ingredients/ai-enrich")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiEnrichIngredientRequest("  paneer  "))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canonicalName").value("Paneer"))
                .andExpect(jsonPath("$.defaultStorageLocation").value("FRIDGE"))
                .andExpect(jsonPath("$.defaultShelfLifeDays").value(5))
                .andExpect(jsonPath("$.shelfLifeDaysByLocation.FRIDGE").value(5))
                .andExpect(jsonPath("$.shelfLifeDaysByLocation.FREEZER").value(90))
                .andExpect(jsonPath("$.shelfLifeDaysByLocation.PANTRY").value(1));

        verifyNoInteractions(aiProviderRouter);
    }

    @Test
    void enrichRejectsBlankNameWith400() throws Exception {
        AuthSession session = registerUserWithProfile("enrich-blank-" + UUID.randomUUID() + "@matra.app", DietaryPreference.VEG);

        mockMvc.perform(post("/api/v1/ingredients/ai-enrich")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\": \"   \"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(aiProviderRouter);
    }

    @Test
    void sanityGuardClampsExcessMacrosAndReconcilesCalories() throws Exception {
        AuthSession session = registerUserWithProfile("enrich-guard-" + UUID.randomUUID() + "@matra.app", DietaryPreference.VEGAN);

        AiEnrichedIngredientDto implausible = new AiEnrichedIngredientDto(
                "Test Macro Clamp",
                DietaryPreference.VEGAN,
                StorageLocation.PANTRY,
                StorageState.DRY,
                999,
                false,
                new BigDecimal("0.50"),
                new BigDecimal("9999.00"),
                new BigDecimal("60.00"),
                new BigDecimal("60.00"),
                new BigDecimal("30.00")
        );

        when(aiProviderRouter.callStructured(anyString(), anyString(), eq(AiEnrichedIngredientDto.class)))
                .thenReturn(implausible);

        mockMvc.perform(post("/api/v1/ingredients/ai-enrich")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiEnrichIngredientRequest("Test Macro Clamp"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.defaultShelfLifeDays").value(365))
                .andExpect(jsonPath("$.dryToCookedFactor").value(1.0));

        IngredientCatalog saved = ingredientCatalogRepository.findFirstByCanonicalNameIgnoreCase("Test Macro Clamp")
                .orElseThrow();
        double macroSum = saved.getProteinPer100g().doubleValue()
                + saved.getCarbsPer100g().doubleValue()
                + saved.getFatsPer100g().doubleValue();
        assertThat(macroSum).isLessThanOrEqualTo(105.0);
        double atwater = saved.getProteinPer100g().doubleValue() * 4.0
                + saved.getCarbsPer100g().doubleValue() * 4.0
                + saved.getFatsPer100g().doubleValue() * 9.0;
        assertThat(Math.abs(saved.getCaloriesPer100g().doubleValue() - atwater)).isLessThanOrEqualTo(50.0);
    }

    @Test
    void checkingLettuceOnSmartGroceryListAutoEnrichesAndStocksIntoFridge() throws Exception {
        AuthSession session = registerUserWithProfile("enrich-grocery-" + UUID.randomUUID() + "@matra.app", DietaryPreference.VEGAN);

        AiEnrichedIngredientDto lettuceAiDto = new AiEnrichedIngredientDto(
                "Lettuce",
                DietaryPreference.VEGAN,
                StorageLocation.FRIDGE,
                StorageState.RAW,
                5,
                false,
                new BigDecimal("1.00"),
                new BigDecimal("15.00"),
                new BigDecimal("1.40"),
                new BigDecimal("2.90"),
                new BigDecimal("0.20")
        );
        when(aiProviderRouter.callStructured(anyString(), anyString(), eq(AiEnrichedIngredientDto.class)))
                .thenReturn(lettuceAiDto);

        // Save an unlinked grocery item directly (simulating an item added before enrichment)
        GroceryItem lettuceItem = groceryItemRepository.saveAndFlush(new GroceryItem(
                session.userId(),
                null,
                "Lettuce",
                new BigDecimal("200.00"),
                GrocerySource.MANUAL_BASIC,
                DietaryPreference.VEGAN,
                false
        ));

        mockMvc.perform(patch("/api/v1/grocery/{id}/toggle", lettuceItem.getId())
                        .header("Authorization", "Bearer " + session.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.isPurchased").value(true))
                .andExpect(jsonPath("$.stockedToInventory").value(true))
                .andExpect(jsonPath("$.stockedLocation").value("FRIDGE"))
                .andExpect(jsonPath("$.stockedGrams").value(200))
                .andExpect(jsonPath("$.defaultStorageLocation").value("FRIDGE"));

        List<InventoryBatch> batches = inventoryBatchRepository.findActiveByUserIdOrderByFifo(session.userId());
        assertThat(batches).hasSize(1);
        assertThat(batches.get(0).getStorageLocation()).isEqualTo(StorageLocation.FRIDGE);
        assertThat(batches.get(0).getStatus()).isEqualTo(BatchStatus.ACTIVE);
        assertThat(batches.get(0).getIngredient().getCanonicalName()).isEqualTo("Lettuce");
    }

    @Test
    void enrichingVariantCreatesDistinctCatalogEntryWhenPartialBaseMatchExists() throws Exception {
        AuthSession session = registerUserWithProfile("enrich-variant-" + UUID.randomUUID() + "@matra.app", DietaryPreference.VEGAN);

        // Verify "Peanut Butter (Unsweetened)" exists in seeded catalog
        assertThat(ingredientCatalogRepository.findFirstByCanonicalNameIgnoreCase("Peanut Butter (Unsweetened)"))
                .isPresent();

        AiEnrichedIngredientDto chocolatePbDto = new AiEnrichedIngredientDto(
                "Chocolate Peanut Butter",
                DietaryPreference.VEGAN,
                StorageLocation.PANTRY,
                StorageState.RAW,
                180,
                false,
                new BigDecimal("1.00"),
                new BigDecimal("590.00"),
                new BigDecimal("20.00"),
                new BigDecimal("32.00"),
                new BigDecimal("42.00")
        );
        when(aiProviderRouter.callStructured(anyString(), anyString(), eq(AiEnrichedIngredientDto.class)))
                .thenReturn(chocolatePbDto);

        mockMvc.perform(post("/api/v1/ingredients/ai-enrich")
                        .header("Authorization", "Bearer " + session.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AiEnrichIngredientRequest("Chocolate Peanut Butter"))))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.canonicalName").value("Chocolate Peanut Butter"))
                .andExpect(jsonPath("$.defaultStorageLocation").value("PANTRY"))
                .andExpect(jsonPath("$.defaultShelfLifeDays").value(180));

        verify(aiProviderRouter, times(1)).callStructured(anyString(), anyString(), eq(AiEnrichedIngredientDto.class));
        assertThat(ingredientCatalogRepository.findFirstByCanonicalNameIgnoreCase("Chocolate Peanut Butter"))
                .isPresent();
    }
}
