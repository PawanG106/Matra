package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.catalog.StorageState;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class IngredientCatalogIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IngredientCatalogRepository ingredientCatalogRepository;

    @Autowired
    private StringRedisTemplate stringRedisTemplate;

    private record AuthInfo(UUID userId, String token) {
    }

    private AuthInfo registerUser(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return new AuthInfo(
                UUID.fromString(json.get("user").get("id").asText()),
                json.get("token").asText()
        );
    }

    @Test
    void flywayV2SeedsAtLeast35RealIngredientsWithValidMacroIntegrity() {
        List<IngredientCatalog> all = ingredientCatalogRepository.findAll();
        assertThat(all.size()).isGreaterThanOrEqualTo(35);

        for (IngredientCatalog item : all) {
            assertThat(item.getCanonicalName()).isNotBlank();
            assertThat(item.getDefaultShelfLifeDays()).isPositive();
            assertThat(item.getDryToCookedFactor()).isGreaterThanOrEqualTo(BigDecimal.ONE);
            assertThat(item.getCaloriesPer100g()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
            assertThat(item.getProteinPer100g()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
            assertThat(item.getCarbsPer100g()).isGreaterThanOrEqualTo(BigDecimal.ZERO);
            assertThat(item.getFatsPer100g()).isGreaterThanOrEqualTo(BigDecimal.ZERO);

            double macroCalories = item.getProteinPer100g().doubleValue() * 4.0
                    + item.getCarbsPer100g().doubleValue() * 4.0
                    + item.getFatsPer100g().doubleValue() * 9.0;
            double listedCalories = item.getCaloriesPer100g().doubleValue();
            assertThat(Math.abs(listedCalories - macroCalories))
                    .as("Calorie-to-macro consistency for %s", item.getCanonicalName())
                    .isLessThanOrEqualTo(50.0);
        }

        IngredientCatalog dryRajma = all.stream()
                .filter(i -> i.getCanonicalName().equals("Dry Rajma"))
                .findFirst()
                .orElseThrow();
        assertThat(dryRajma.getDietaryTag()).isEqualTo(DietaryPreference.VEGAN);
        assertThat(dryRajma.getStorageState()).isEqualTo(StorageState.DRY);
        assertThat(dryRajma.getDefaultStorageLocation()).isEqualTo(StorageLocation.PANTRY);
        assertThat(dryRajma.getDryToCookedFactor()).isGreaterThanOrEqualTo(new BigDecimal("2.00"));
    }

    @Test
    void dietaryFilteringEnforcesVeganVegAndNonVegRules() throws Exception {
        AuthInfo auth = registerUser("catalog-dietary@matra.app");

        // VEGAN: excludes Paneer, Curd (Dahi), Chicken Breast (Raw)
        MvcResult veganResult = mockMvc.perform(get("/api/v1/ingredients/search")
                        .param("dietary", "VEGAN")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode veganItems = objectMapper.readTree(veganResult.getResponse().getContentAsString());
        List<String> veganNames = veganItems.findValuesAsText("canonicalName");
        assertThat(veganNames).contains("Dry Rajma", "Tofu", "Soya Chunks (Dry)");
        assertThat(veganNames).doesNotContain("Paneer", "Curd (Dahi)", "Chicken Breast (Raw)", "Whole Eggs");

        // VEG: includes Paneer and Dry Rajma, excludes Chicken Breast (Raw) and Whole Eggs
        MvcResult vegResult = mockMvc.perform(get("/api/v1/ingredients/search")
                        .param("dietary", "VEG")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode vegItems = objectMapper.readTree(vegResult.getResponse().getContentAsString());
        List<String> vegNames = vegItems.findValuesAsText("canonicalName");
        assertThat(vegNames).contains("Paneer", "Dry Rajma", "Curd (Dahi)");
        assertThat(vegNames).doesNotContain("Chicken Breast (Raw)", "Whole Eggs");

        // NON_VEG: includes all
        MvcResult nonVegResult = mockMvc.perform(get("/api/v1/ingredients/search")
                        .param("dietary", "NON_VEG")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode nonVegItems = objectMapper.readTree(nonVegResult.getResponse().getContentAsString());
        List<String> nonVegNames = nonVegItems.findValuesAsText("canonicalName");
        assertThat(nonVegNames).contains("Chicken Breast (Raw)", "Whole Eggs", "Paneer", "Dry Rajma");
    }

    @Test
    void searchDefaultsToAuthenticatedUserProfileDietaryPreference() throws Exception {
        AuthInfo auth = registerUser("catalog-profile-diet@matra.app");

        UpsertProfileRequest profileRequest = new UpsertProfileRequest(
                new BigDecimal("70.00"),
                new BigDecimal("175.00"),
                27,
                Gender.MALE,
                ActivityLevel.MODERATE,
                new BigDecimal("68.00"),
                8,
                DietaryPreference.VEG
        );
        mockMvc.perform(put("/api/v1/profile")
                        .header("Authorization", "Bearer " + auth.token())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(profileRequest)))
                .andExpect(status().isOk());

        MvcResult result = mockMvc.perform(get("/api/v1/ingredients/search")
                        .param("q", "chicken")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode items = objectMapper.readTree(result.getResponse().getContentAsString());
        assertThat(items).isEmpty();
    }

    @Test
    void searchCachesResultsInRedisAndServesSubsequentReadsFromCache() throws Exception {
        AuthInfo auth = registerUser("catalog-cache@matra.app");
        String cacheKey = "matra:catalog:search:VEG:paneer";
        stringRedisTemplate.delete(cacheKey);

        MvcResult first = mockMvc.perform(get("/api/v1/ingredients/search")
                        .param("q", "  Paneer ")
                        .param("dietary", "VEG")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].canonicalName").value("Paneer"))
                .andExpect(jsonPath("$[0].per100gMacros.calories").value(265))
                .andExpect(jsonPath("$[0].isHighProteinPerishable").value(true))
                .andExpect(jsonPath("$[0].dietaryTags[0]").value("VEG"))
                .andReturn();

        assertThat(stringRedisTemplate.hasKey(cacheKey)).isTrue();
        String cachedJson = stringRedisTemplate.opsForValue().get(cacheKey);
        assertThat(cachedJson).contains("Paneer");

        MvcResult second = mockMvc.perform(get("/api/v1/ingredients/search")
                        .param("q", "paneer")
                        .param("dietary", "VEG")
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andReturn();

        assertThat(second.getResponse().getContentAsString())
                .isEqualTo(first.getResponse().getContentAsString());

        stringRedisTemplate.delete(cacheKey);
    }

    @Test
    void getIngredientByIdReturnsItemOr404AndRequiresAuth() throws Exception {
        mockMvc.perform(get("/api/v1/ingredients/search"))
                .andExpect(status().isUnauthorized());

        AuthInfo auth = registerUser("catalog-by-id@matra.app");
        IngredientCatalog paneer = ingredientCatalogRepository.findAll().stream()
                .filter(i -> i.getCanonicalName().equals("Paneer"))
                .findFirst()
                .orElseThrow();

        mockMvc.perform(get("/api/v1/ingredients/" + paneer.getId())
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.canonicalName").value("Paneer"))
                .andExpect(jsonPath("$.defaultStorageLocation").value("FRIDGE"))
                .andExpect(jsonPath("$.storageState").value("RAW"));

        mockMvc.perform(get("/api/v1/ingredients/" + UUID.randomUUID())
                        .header("Authorization", "Bearer " + auth.token()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
