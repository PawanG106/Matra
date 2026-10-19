package com.matra.catalog;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.profile.DietaryPreference;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class IngredientSearchService {

    private static final Logger log = LoggerFactory.getLogger(IngredientSearchService.class);
    public static final String CACHE_KEY_PREFIX = "matra:catalog:search:";
    private static final Duration CACHE_TTL = Duration.ofMinutes(60);
    private static final int DEFAULT_LIST_LIMIT = 50;
    private static final int SEARCH_LIMIT = 25;
    private static final TypeReference<List<IngredientCatalogItem>> ITEM_LIST_TYPE = new TypeReference<>() {
    };

    private final IngredientCatalogRepository ingredientCatalogRepository;
    private final UserProfileRepository userProfileRepository;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final ObjectProvider<EmbeddingModel> embeddingModelProvider;

    public IngredientSearchService(
            IngredientCatalogRepository ingredientCatalogRepository,
            UserProfileRepository userProfileRepository,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper,
            ObjectProvider<EmbeddingModel> embeddingModelProvider
    ) {
        this.ingredientCatalogRepository = ingredientCatalogRepository;
        this.userProfileRepository = userProfileRepository;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.embeddingModelProvider = embeddingModelProvider;
    }

    public List<IngredientCatalogItem> search(UUID userId, String query, DietaryPreference dietaryOverride) {
        DietaryPreference effectiveDietary = resolveDietaryPreference(userId, dietaryOverride);
        String normalizedQuery = normalizeQuery(query);
        String cacheKey = CACHE_KEY_PREFIX + effectiveDietary.name() + ":" + normalizedQuery;

        String cached = stringRedisTemplate.opsForValue().get(cacheKey);
        if (cached != null) {
            try {
                return objectMapper.readValue(cached, ITEM_LIST_TYPE);
            } catch (JsonProcessingException ignored) {
                // Fall through and recompute if cached payload cannot be parsed
            }
        }

        List<String> allowedTags = allowedDietaryTags(effectiveDietary);
        List<IngredientCatalog> entities;
        if (normalizedQuery.isEmpty()) {
            entities = ingredientCatalogRepository.findAllByDietaryTags(allowedTags, DEFAULT_LIST_LIMIT);
        } else {
            entities = searchWithVectorOrText(normalizedQuery, allowedTags);
        }

        List<IngredientCatalogItem> items = entities.stream()
                .map(IngredientCatalogItem::from)
                .toList();

        try {
            stringRedisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(items), CACHE_TTL);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize ingredient search results", e);
        }

        return items;
    }

    public IngredientCatalogItem getById(UUID id) {
        return ingredientCatalogRepository.findById(id)
                .map(IngredientCatalogItem::from)
                .orElseThrow(() -> new IngredientNotFoundException(id));
    }

    public void evictSearchCache() {
        try {
            Set<String> keys = stringRedisTemplate.keys(CACHE_KEY_PREFIX + "*");
            if (keys != null && !keys.isEmpty()) {
                stringRedisTemplate.delete(keys);
            }
        } catch (RuntimeException ex) {
            log.warn("Failed to evict ingredient search cache: {}", ex.getMessage());
        }
    }

    private DietaryPreference resolveDietaryPreference(UUID userId, DietaryPreference dietaryOverride) {
        if (dietaryOverride != null) {
            return dietaryOverride;
        }
        return userProfileRepository.findById(userId)
                .map(UserProfile::getDietaryPreference)
                .orElse(DietaryPreference.NON_VEG);
    }

    private List<String> allowedDietaryTags(DietaryPreference preference) {
        return switch (preference) {
            case VEGAN -> List.of("VEGAN");
            case VEG -> List.of("VEG", "VEGAN");
            case NON_VEG -> List.of("VEG", "VEGAN", "NON_VEG");
        };
    }

    private List<IngredientCatalog> searchWithVectorOrText(String normalizedQuery, List<String> allowedTags) {
        EmbeddingModel embeddingModel = embeddingModelProvider.getIfAvailable();
        if (embeddingModel != null) {
            try {
                float[] vector = embeddingModel.embed(normalizedQuery);
                if (vector != null && vector.length > 0) {
                    List<IngredientCatalog> vectorMatches = ingredientCatalogRepository.searchByVector(
                            toVectorLiteral(vector),
                            allowedTags,
                            SEARCH_LIMIT
                    );
                    if (!vectorMatches.isEmpty()) {
                        return vectorMatches;
                    }
                }
            } catch (RuntimeException ignored) {
                // Fall back to deterministic ILIKE / token-ranked text search when AI key is absent/placeholder
            }
        }

        List<IngredientCatalog> phraseMatches = ingredientCatalogRepository.searchByText(
                normalizedQuery,
                normalizedQuery + "%",
                "%" + normalizedQuery + "%",
                allowedTags,
                SEARCH_LIMIT
        );
        if (!phraseMatches.isEmpty()) {
            return phraseMatches;
        }

        String[] tokens = normalizedQuery.split(" ");
        if (tokens.length <= 1) {
            return List.of();
        }

        return searchByTokens(tokens, allowedTags);
    }

    private List<IngredientCatalog> searchByTokens(String[] tokens, List<String> allowedTags) {
        Map<UUID, IngredientCatalog> byId = new LinkedHashMap<>();
        Map<UUID, Integer> matchCounts = new LinkedHashMap<>();

        for (String token : tokens) {
            if (token.isBlank()) {
                continue;
            }
            List<IngredientCatalog> matches = ingredientCatalogRepository.searchByText(
                    token,
                    token + "%",
                    "%" + token + "%",
                    allowedTags,
                    SEARCH_LIMIT
            );
            for (IngredientCatalog item : matches) {
                byId.putIfAbsent(item.getId(), item);
                matchCounts.merge(item.getId(), 1, Integer::sum);
            }
        }

        List<IngredientCatalog> ranked = new ArrayList<>(byId.values());
        ranked.sort(Comparator
                .<IngredientCatalog, Integer>comparing(item -> matchCounts.getOrDefault(item.getId(), 0))
                .reversed()
                .thenComparing(IngredientCatalog::getCanonicalName));

        return ranked.size() > SEARCH_LIMIT ? ranked.subList(0, SEARCH_LIMIT) : ranked;
    }

    private String normalizeQuery(String query) {
        if (query == null) {
            return "";
        }
        return query.trim().toLowerCase(Locale.ROOT).replaceAll("\\s+", " ");
    }

    private String toVectorLiteral(float[] vector) {
        StringBuilder sb = new StringBuilder(vector.length * 10);
        sb.append('[');
        for (int i = 0; i < vector.length; i++) {
            if (i > 0) {
                sb.append(',');
            }
            sb.append(vector[i]);
        }
        sb.append(']');
        return sb.toString();
    }
}
