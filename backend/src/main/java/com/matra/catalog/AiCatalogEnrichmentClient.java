package com.matra.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Calls the Gemini {@code generateContent} API with strict JSON Schema enforcement
 * ({@code responseSchema}) and a 3-second HTTP timeout to normalize and enrich pantry items.
 */
@Component
public class AiCatalogEnrichmentClient {

    private final GeminiCatalogProperties properties;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    @Autowired
    public AiCatalogEnrichmentClient(GeminiCatalogProperties properties, ObjectMapper objectMapper) {
        this(properties, objectMapper, buildDefaultRestClient(properties));
    }

    AiCatalogEnrichmentClient(GeminiCatalogProperties properties, ObjectMapper objectMapper, RestClient restClient) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.restClient = restClient;
    }

    private static RestClient buildDefaultRestClient(GeminiCatalogProperties properties) {
        int timeoutMs = (int) Math.max(500L, properties.getTimeoutMs());
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        requestFactory.setReadTimeout(Duration.ofMillis(timeoutMs));

        String baseUrl = properties.getBaseUrl().endsWith("/")
                ? properties.getBaseUrl().substring(0, properties.getBaseUrl().length() - 1)
                : properties.getBaseUrl();

        return RestClient.builder()
                .baseUrl(baseUrl)
                .requestFactory(requestFactory)
                .build();
    }

    public AiCatalogEnrichmentResult enrich(String rawInput) {
        if (!StringUtils.hasText(properties.getApiKey())) {
            throw new AiCatalogEnrichmentException("ai.gemini.api-key is not configured");
        }

        Map<String, Object> requestBody = buildRequestBody(rawInput);
        try {
            String rawResponse = restClient.post()
                    .uri(uriBuilder -> uriBuilder
                            .path("/v1beta/models/{model}:generateContent")
                            .queryParam("key", properties.getApiKey())
                            .build(properties.getModel()))
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(requestBody)
                    .retrieve()
                    .body(String.class);

            if (!StringUtils.hasText(rawResponse)) {
                throw new AiCatalogEnrichmentException("Gemini returned an empty response body");
            }

            JsonNode root = objectMapper.readTree(rawResponse);
            JsonNode textNode = root.path("candidates").path(0).path("content").path("parts").path(0).path("text");
            if (textNode.isMissingNode() || !StringUtils.hasText(textNode.asText())) {
                throw new AiCatalogEnrichmentException("Gemini response did not contain candidate JSON text");
            }

            return objectMapper.readValue(textNode.asText(), AiCatalogEnrichmentResult.class);
        } catch (AiCatalogEnrichmentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AiCatalogEnrichmentException("Gemini enrichment request failed: " + ex.getMessage(), ex);
        }
    }

    private Map<String, Object> buildRequestBody(String rawInput) {
        String prompt = """
                You are a grocery and pantry catalog normalizer.
                Evaluate the user input: "%s"
                1. Determine if it is a real food, beverage, ingredient, or household pantry consumable (isValidFoodOrPantryItem).
                   Reject gibberish (e.g. "asdfgh"), electronics (e.g. "laptop"), or non-pantry concepts (e.g. "homework").
                2. Produce a clean, capitalized singular displayName (e.g. "red onions" -> "Red Onion").
                3. Produce a lowercase singular canonical normalizedName (e.g. "red onion").
                4. Choose the best matching category, defaultUnit, and realistic avgShelfLifeDays.
                """.formatted(rawInput.replace("\"", "'"));

        Map<String, Object> propertiesSchema = new LinkedHashMap<>();
        propertiesSchema.put("isValidFoodOrPantryItem", Map.of("type", "BOOLEAN"));
        propertiesSchema.put("displayName", Map.of("type", "STRING"));
        propertiesSchema.put("normalizedName", Map.of("type", "STRING"));
        propertiesSchema.put("category", Map.of(
                "type", "STRING",
                "enum", Arrays.stream(ItemCategory.values()).map(Enum::name).toList()
        ));
        propertiesSchema.put("defaultUnit", Map.of(
                "type", "STRING",
                "enum", Arrays.stream(MeasurementUnit.values()).map(Enum::name).toList()
        ));
        propertiesSchema.put("avgShelfLifeDays", Map.of("type", "INTEGER"));

        Map<String, Object> responseSchema = new LinkedHashMap<>();
        responseSchema.put("type", "OBJECT");
        responseSchema.put("properties", propertiesSchema);
        responseSchema.put("required", List.of(
                "isValidFoodOrPantryItem",
                "displayName",
                "normalizedName",
                "category",
                "defaultUnit",
                "avgShelfLifeDays"
        ));

        Map<String, Object> generationConfig = new LinkedHashMap<>();
        generationConfig.put("temperature", 0.1);
        generationConfig.put("responseMimeType", "application/json");
        generationConfig.put("responseSchema", responseSchema);

        return Map.of(
                "contents", List.of(Map.of("parts", List.of(Map.of("text", prompt)))),
                "generationConfig", generationConfig
        );
    }
}
