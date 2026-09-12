package com.matra;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.auth.RegisterRequest;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageLocation;
import com.matra.inventory.AddInventoryBatchRequest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Transactional
class InventoryBatchIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private IngredientCatalogRepository ingredientCatalogRepository;

    private String registerAndGetToken(String email) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new RegisterRequest(email, "strongPassword123"))))
                .andExpect(status().isCreated())
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("token").asText();
    }

    private IngredientCatalog findCatalogIngredient(String canonicalName) {
        return ingredientCatalogRepository.findAll().stream()
                .filter(i -> i.getCanonicalName().equals(canonicalName))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing seeded ingredient: " + canonicalName));
    }

    @Test
    void multiBatchSameIngredientAggregatesTotalGramsAndOrdersByStrictFifo() throws Exception {
        String token = registerAndGetToken("inventory-fifo@matra.app");
        IngredientCatalog paneer = findCatalogIngredient("Paneer");

        LocalDate laterPurchase = LocalDate.now().minusDays(1);
        LocalDate laterExpiry = LocalDate.now().plusDays(6);
        LocalDate earlierPurchase = LocalDate.now().minusDays(3);
        LocalDate earlierExpiry = LocalDate.now().plusDays(2);

        // Insert later-expiring batch first to verify FIFO sorting is not insertion order
        AddInventoryBatchRequest newerBatch = new AddInventoryBatchRequest(
                paneer.getId(),
                new BigDecimal("250.00"),
                StorageLocation.FRIDGE,
                laterPurchase,
                laterExpiry
        );
        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(newerBatch)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.canonicalName").value("Paneer"))
                .andExpect(jsonPath("$.status").value("ACTIVE"));

        AddInventoryBatchRequest olderBatch = new AddInventoryBatchRequest(
                paneer.getId(),
                new BigDecimal("150.00"),
                StorageLocation.FRIDGE,
                earlierPurchase,
                earlierExpiry
        );
        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(olderBatch)))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zones.FRIDGE", hasSize(1)))
                .andExpect(jsonPath("$.zones.FRIDGE[0].ingredientId").value(paneer.getId().toString()))
                .andExpect(jsonPath("$.zones.FRIDGE[0].totalRemainingGrams").value(400.00))
                .andExpect(jsonPath("$.zones.FRIDGE[0].earliestExpiryDate").value(earlierExpiry.toString()))
                .andExpect(jsonPath("$.zones.FRIDGE[0].earliestDaysUntilExpiry").value(2))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches", hasSize(2)))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[0].expectedExpiryDate").value(earlierExpiry.toString()))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[0].remainingGrams").value(150.00))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[0].fifoPriorityOrder").value(1))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[1].expectedExpiryDate").value(laterExpiry.toString()))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[1].remainingGrams").value(250.00))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[1].fifoPriorityOrder").value(2));
    }

    @Test
    void tieBreakingOnSameExpectedExpiryDateOrdersByPurchaseDateAsc() throws Exception {
        String token = registerAndGetToken("inventory-tiebreak@matra.app");
        IngredientCatalog tofu = findCatalogIngredient("Tofu");

        LocalDate sharedExpiry = LocalDate.now().plusDays(4);
        LocalDate newerPurchase = LocalDate.now();
        LocalDate olderPurchase = LocalDate.now().minusDays(2);

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                tofu.getId(),
                                new BigDecimal("200.00"),
                                StorageLocation.FRIDGE,
                                newerPurchase,
                                sharedExpiry
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                tofu.getId(),
                                new BigDecimal("100.00"),
                                StorageLocation.FRIDGE,
                                olderPurchase,
                                sharedExpiry
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches", hasSize(2)))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[0].purchaseDate").value(olderPurchase.toString()))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[0].remainingGrams").value(100.00))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[0].fifoPriorityOrder").value(1))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[1].purchaseDate").value(newerPurchase.toString()))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[1].remainingGrams").value(200.00))
                .andExpect(jsonPath("$.zones.FRIDGE[0].batches[1].fifoPriorityOrder").value(2));
    }

    @Test
    void omittedOptionalFieldsApplyCatalogDefaults() throws Exception {
        String token = registerAndGetToken("inventory-defaults@matra.app");
        IngredientCatalog dryRajma = findCatalogIngredient("Dry Rajma");

        LocalDate today = LocalDate.now();
        LocalDate expectedDefaultExpiry = today.plusDays(dryRajma.getDefaultShelfLifeDays());

        AddInventoryBatchRequest requestWithDefaults = new AddInventoryBatchRequest(
                dryRajma.getId(),
                new BigDecimal("500.00"),
                null,
                null,
                null
        );

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(requestWithDefaults)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.storageLocation").value(dryRajma.getDefaultStorageLocation().name()))
                .andExpect(jsonPath("$.purchaseDate").value(today.toString()))
                .andExpect(jsonPath("$.expectedExpiryDate").value(expectedDefaultExpiry.toString()))
                .andExpect(jsonPath("$.daysUntilExpiry").value(dryRajma.getDefaultShelfLifeDays()));
    }

    @Test
    void storageZonesAndCountsAreSeparatedAcrossFridgeFreezerAndPantry() throws Exception {
        String token = registerAndGetToken("inventory-zones@matra.app");
        IngredientCatalog paneer = findCatalogIngredient("Paneer");
        IngredientCatalog dryRajma = findCatalogIngredient("Dry Rajma");
        IngredientCatalog chicken = findCatalogIngredient("Chicken Breast (Raw)");

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                paneer.getId(),
                                new BigDecimal("200.00"),
                                StorageLocation.FRIDGE,
                                null,
                                null
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                chicken.getId(),
                                new BigDecimal("500.00"),
                                StorageLocation.FREEZER,
                                null,
                                null
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                dryRajma.getId(),
                                new BigDecimal("1000.00"),
                                StorageLocation.PANTRY,
                                null,
                                null
                        ))))
                .andExpect(status().isCreated());

        mockMvc.perform(get("/api/v1/inventory")
                        .header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.zones.FRIDGE", hasSize(1)))
                .andExpect(jsonPath("$.zones.FREEZER", hasSize(1)))
                .andExpect(jsonPath("$.zones.PANTRY", hasSize(1)))
                .andExpect(jsonPath("$.zones.FRIDGE[0].canonicalName").value("Paneer"))
                .andExpect(jsonPath("$.zones.FREEZER[0].canonicalName").value("Chicken Breast (Raw)"))
                .andExpect(jsonPath("$.zones.PANTRY[0].canonicalName").value("Dry Rajma"))
                .andExpect(jsonPath("$.counts.FRIDGE").value(1))
                .andExpect(jsonPath("$.counts.FREEZER").value(1))
                .andExpect(jsonPath("$.counts.PANTRY").value(1));
    }

    @Test
    void validationRejectsNonPositiveGramsAndUnknownIngredient() throws Exception {
        String token = registerAndGetToken("inventory-validation@matra.app");
        IngredientCatalog paneer = findCatalogIngredient("Paneer");

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                paneer.getId(),
                                BigDecimal.ZERO,
                                StorageLocation.FRIDGE,
                                null,
                                null
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.grams").exists());

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                paneer.getId(),
                                new BigDecimal("-5.00"),
                                StorageLocation.FRIDGE,
                                null,
                                null
                        ))))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors.grams").exists());

        mockMvc.perform(post("/api/v1/inventory/batches")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(new AddInventoryBatchRequest(
                                UUID.randomUUID(),
                                new BigDecimal("100.00"),
                                StorageLocation.FRIDGE,
                                null,
                                null
                        ))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }
}
