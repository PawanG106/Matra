package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.AiCatalogEnrichmentClient;
import com.matra.catalog.AiCatalogEnrichmentResult;
import com.matra.catalog.CatalogItem;
import com.matra.catalog.CatalogItemRepository;
import com.matra.catalog.ItemCategory;
import com.matra.catalog.MeasurementUnit;
import com.matra.pantry.AddPantryItemRequest;
import com.matra.pantry.PantryItemRepository;
import org.junit.jupiter.api.AfterEach;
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

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class CatalogLazySeedingIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CatalogItemRepository catalogItemRepository;

    @Autowired
    private PantryItemRepository pantryItemRepository;

    @MockitoBean
    private AiCatalogEnrichmentClient aiCatalogEnrichmentClient;

    @AfterEach
    void cleanupCatalog() {
        pantryItemRepository.deleteAll();
        catalogItemRepository.findByNormalizedName("red onion")
                .ifPresent(catalogItemRepository::delete);
    }

    private String registerAndGetToken(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("token").asText();
    }

    @Test
    void pantryAddEnrichesOnMissThenHitsCacheAndSupportsFuzzySearch() throws Exception {
        String token = registerAndGetToken("lazy-catalog@matra.app");

        when(aiCatalogEnrichmentClient.enrich("red onions")).thenReturn(new AiCatalogEnrichmentResult(
                true,
                "Red Onion",
                "red onion",
                ItemCategory.PRODUCE,
                MeasurementUnit.GRAMS,
                14
        ));

        AddPantryItemRequest firstRequest = new AddPantryItemRequest(
                "red onions",
                new BigDecimal("500.00"),
                null,
                null
        );

        mockMvc.perform(post("/api/pantry/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(firstRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName").value("Red Onion"))
                .andExpect(jsonPath("$.normalizedName").value("red onion"))
                .andExpect(jsonPath("$.category").value("PRODUCE"))
                .andExpect(jsonPath("$.unit").value("GRAMS"))
                .andExpect(jsonPath("$.aiEnriched").value(true));

        // Second request with canonical name should hit DB cache with 0 additional AI calls
        AddPantryItemRequest secondRequest = new AddPantryItemRequest(
                "  Red Onion ",
                new BigDecimal("250.00"),
                MeasurementUnit.GRAMS,
                null
        );

        mockMvc.perform(post("/api/pantry/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(secondRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.displayName").value("Red Onion"));

        verify(aiCatalogEnrichmentClient, times(1)).enrich(anyString());
        assertThat(catalogItemRepository.findByNormalizedName("red onion")).isPresent();

        // Fuzzy search endpoint returns the seeded item
        mockMvc.perform(get("/api/catalog/search")
                        .param("q", "oni")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].displayName").value("Red Onion"));
    }

    @Test
    void garbageInputReturnsBadRequestAndDoesNotPersistCatalogItem() throws Exception {
        String token = registerAndGetToken("garbage-catalog@matra.app");

        when(aiCatalogEnrichmentClient.enrich("asdfgh")).thenReturn(new AiCatalogEnrichmentResult(
                false,
                "Asdfgh",
                "asdfgh",
                ItemCategory.OTHER,
                MeasurementUnit.PIECES,
                0
        ));

        AddPantryItemRequest request = new AddPantryItemRequest(
                "asdfgh",
                new BigDecimal("1.00"),
                null,
                null
        );

        mockMvc.perform(post("/api/pantry/items")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").exists());

        assertThat(catalogItemRepository.findByNormalizedName("asdfgh")).isEmpty();
    }
}
