package com.matra.meals;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.ai.AiProviderException;
import com.matra.ai.AiProviderRouter;
import com.matra.catalog.IngredientCatalog;
import com.matra.dashboard.DashboardService;
import com.matra.dashboard.DashboardSummaryResponse;
import com.matra.dashboard.MacroBreakdown;
import com.matra.inventory.InventoryBatch;
import com.matra.inventory.InventoryBatchRepository;
import com.matra.profile.DietaryPreference;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import com.matra.ratelimit.RateLimitService;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

@Service
public class MealGenerationService {

    public static final String SESSION_KEY_PREFIX = "matra:meal-session:";
    public static final String USER_ACTIVE_SESSION_KEY_PREFIX = "matra:user-active-meal-session:";
    public static final Duration SESSION_TTL = Duration.ofMinutes(30);
    private static final int EXPIRY_URGENCY_DAYS = 2;

    private final UserProfileRepository userProfileRepository;
    private final DashboardService dashboardService;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final AiProviderRouter aiProviderRouter;
    private final MealMacroVerifier mealMacroVerifier;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;
    private final RateLimitService rateLimitService;

    public MealGenerationService(
            UserProfileRepository userProfileRepository,
            DashboardService dashboardService,
            InventoryBatchRepository inventoryBatchRepository,
            AiProviderRouter aiProviderRouter,
            MealMacroVerifier mealMacroVerifier,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper,
            RateLimitService rateLimitService
    ) {
        this.userProfileRepository = userProfileRepository;
        this.dashboardService = dashboardService;
        this.inventoryBatchRepository = inventoryBatchRepository;
        this.aiProviderRouter = aiProviderRouter;
        this.mealMacroVerifier = mealMacroVerifier;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
        this.rateLimitService = rateLimitService;
    }

    @Transactional(readOnly = true)
    public MealGenerationResponse generateMeals(UUID userId, GenerateMealsRequest request) {
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseThrow(() -> new ProfileRequiredException("Complete your profile before generating meals"));

        List<InventoryBatch> activeBatches = inventoryBatchRepository.findActiveByUserIdOrderByFifo(userId);
        Map<UUID, AggregatedIngredient> inventoryByIngredient = aggregateActiveInventory(activeBatches);
        if (inventoryByIngredient.isEmpty()) {
            throw new InsufficientStockException("Add at least one active ingredient to your inventory before generating meals");
        }

        rateLimitService.consumeMealGenerationQuota(userId, request.mealSlot());

        DashboardSummaryResponse summary = dashboardService.getSummary(userId);
        MacroBreakdown remainingBudget = summary.remaining();
        boolean prioritizeExpiring = request.isPrioritizeExpiring();

        String systemPrompt = buildSystemPrompt(profile.getDietaryPreference(), prioritizeExpiring);
        String userPrompt = buildUserPrompt(request.mealSlot(), prioritizeExpiring, profile.getDietaryPreference(), remainingBudget, inventoryByIngredient);

        LlmMealGenerationResponse llmResponse = aiProviderRouter.callStructured(
                systemPrompt,
                userPrompt,
                LlmMealGenerationResponse.class
        );

        if (llmResponse == null || llmResponse.options() == null || llmResponse.options().isEmpty()) {
            throw new AiProviderException("AI provider returned no meal options");
        }

        MealMacroVerifier.VerificationResult verification = mealMacroVerifier.verify(
                llmResponse.options(),
                inventoryByIngredient,
                remainingBudget,
                profile.getDietaryPreference()
        );

        UUID sessionId = UUID.randomUUID();
        MealGenerationResponse response = new MealGenerationResponse(
                sessionId,
                request.mealSlot(),
                prioritizeExpiring,
                profile.getDietaryPreference(),
                remainingBudget,
                verification.options(),
                verification.shortfallProteinG(),
                verification.shortfallCalories(),
                verification.recommendedProteinStaples()
        );

        cacheSession(sessionId, userId, response);
        return response;
    }

    private Map<UUID, AggregatedIngredient> aggregateActiveInventory(List<InventoryBatch> activeBatches) {
        LocalDate urgentCutoff = LocalDate.now().plusDays(EXPIRY_URGENCY_DAYS);
        Map<UUID, AggregatedIngredient> aggregated = new LinkedHashMap<>();

        for (InventoryBatch batch : activeBatches) {
            if (batch.getRemainingGrams() == null || batch.getRemainingGrams().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            IngredientCatalog ingredient = batch.getIngredient();
            UUID ingredientId = ingredient.getId();
            AggregatedIngredient existing = aggregated.get(ingredientId);
            if (existing == null) {
                LocalDate earliestExpiry = batch.getExpectedExpiryDate();
                boolean expiringSoon = !earliestExpiry.isAfter(urgentCutoff);
                aggregated.put(ingredientId, new AggregatedIngredient(
                        ingredient,
                        batch.getRemainingGrams(),
                        earliestExpiry,
                        expiringSoon
                ));
            } else {
                aggregated.put(ingredientId, new AggregatedIngredient(
                        existing.ingredient(),
                        existing.availableGrams().add(batch.getRemainingGrams()),
                        existing.earliestExpiryDate(),
                        existing.expiringWithin48h()
                ));
            }
        }
        return aggregated;
    }

    private String buildSystemPrompt(DietaryPreference dietaryPreference, boolean prioritizeExpiring) {
        String expiryRule = prioritizeExpiring
                ? "3. EXPIRY PRIORITIZATION (ENABLED): Strongly prioritize ingredients marked [EXPIRING <=48H] across the meal options."
                : "3. EXPIRY PRIORITIZATION (DISABLED): Choose the best macro-fitting combination from active inventory.";

        return """
                You are Matra's precision culinary nutrition planner. Generate 3 distinct, practical meal options strictly grounded in the user's active kitchen inventory.

                NON-NEGOTIABLE RULES:
                1. DIETARY LOCK: Strictly obey the user's dietary preference (%s). Never include or suggest ingredients or cooking fats that violate %s.
                2. STRICT INVENTORY GROUNDING: Every item in `ingredients` MUST use an exact `ingredientId` from the Active Inventory list provided by the user, and `storedGramsToDeduct` MUST NOT exceed that ingredient's `availableGrams`. Never invent `ingredientId` values.
                %s
                4. UNTRACKED PANTRY ITEMS: You may use untracked dry spices/seasonings in `cookingSteps`, and untracked cooking fats (`oil`, `ghee`, `butter` — respecting %s) in `untrackedFats` with exact `grams`.
                5. WEIGHING & DEDUCTION: For each ingredient line, `storedGramsToDeduct` is the raw/stored grams to deduct from inventory, `displayGramsToWeigh` is the weight the user should weigh (`storedGramsToDeduct * dryToCookedFactor` when `weighingMode` is `"COOKED"`, or `storedGramsToDeduct` when `weighingMode` is `"RAW"`).
                6. OUTPUT COUNT: Return exactly 3 distinct meal options in `options`.
                """.formatted(dietaryPreference.name(), dietaryPreference.name(), expiryRule, dietaryPreference.name());
    }

    private String buildUserPrompt(
            MealSlot mealSlot,
            boolean prioritizeExpiring,
            DietaryPreference dietaryPreference,
            MacroBreakdown remainingBudget,
            Map<UUID, AggregatedIngredient> inventoryByIngredient
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("Meal Slot: ").append(mealSlot.name()).append("\n");
        sb.append("Dietary Preference: ").append(dietaryPreference.name()).append("\n");
        sb.append("Prioritize Expiring (<=48h): ").append(prioritizeExpiring).append("\n");
        sb.append("Remaining Daily Macro Budget: ")
                .append(remainingBudget.calories()).append(" kcal, ")
                .append(remainingBudget.proteinG()).append("g protein, ")
                .append(remainingBudget.carbsG()).append("g carbs, ")
                .append(remainingBudget.fatsG()).append("g fats\n\n");
        sb.append("Active Inventory (FIFO ordered):\n");

        for (AggregatedIngredient item : inventoryByIngredient.values()) {
            IngredientCatalog ing = item.ingredient();
            sb.append("- ingredientId=").append(ing.getId())
                    .append(" | name=\"").append(ing.getCanonicalName()).append("\"")
                    .append(" | dietaryTag=").append(ing.getDietaryTag().name())
                    .append(" | availableGrams=").append(item.availableGrams())
                    .append(" | earliestExpiry=").append(item.earliestExpiryDate())
                    .append(" | storageState=").append(ing.getStorageState().name())
                    .append(" | dryToCookedFactor=").append(ing.getDryToCookedFactor());
            if (item.expiringWithin48h()) {
                sb.append(" | [EXPIRING <=48H]");
            }
            sb.append("\n");
        }
        return sb.toString();
    }

    private void cacheSession(UUID sessionId, UUID userId, MealGenerationResponse response) {
        String cacheKey = SESSION_KEY_PREFIX + sessionId;
        MealSessionPayload payload = new MealSessionPayload(
                sessionId,
                userId,
                response.mealSlot(),
                response.prioritizeExpiring(),
                response.dietaryPreference(),
                response.remainingBudget(),
                response.options(),
                response.shortfallProteinG(),
                response.shortfallCalories(),
                response.recommendedProteinStaples(),
                null,
                null
        );
        try {
            stringRedisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(payload), SESSION_TTL);
            stringRedisTemplate.opsForValue().set(
                    USER_ACTIVE_SESSION_KEY_PREFIX + userId,
                    sessionId.toString(),
                    SESSION_TTL
            );
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize meal generation session", e);
        }
    }

    /**
     * Loads the user's currently active meal session from Redis, if present and valid.
     */
    public Optional<MealGenerationResponse> getActiveSession(UUID userId) {
        String activeSessionIdRaw = stringRedisTemplate.opsForValue().get(USER_ACTIVE_SESSION_KEY_PREFIX + userId);
        if (activeSessionIdRaw == null || activeSessionIdRaw.isBlank()) {
            return Optional.empty();
        }

        UUID sessionId;
        try {
            sessionId = UUID.fromString(activeSessionIdRaw.trim());
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }

        String rawPayload = stringRedisTemplate.opsForValue().get(SESSION_KEY_PREFIX + sessionId);
        if (rawPayload == null || rawPayload.isBlank()) {
            return Optional.empty();
        }

        try {
            MealSessionPayload payload = objectMapper.readValue(rawPayload, MealSessionPayload.class);
            if (!userId.equals(payload.userId())) {
                return Optional.empty();
            }
            return Optional.of(MealGenerationResponse.fromSession(payload));
        } catch (JsonProcessingException e) {
            return Optional.empty();
        }
    }

    /**
     * Clears the user's active meal session pointer and its cached session payload from Redis.
     */
    public void clearActiveSession(UUID userId) {
        String activeKey = USER_ACTIVE_SESSION_KEY_PREFIX + userId;
        String activeSessionIdRaw = stringRedisTemplate.opsForValue().get(activeKey);
        if (activeSessionIdRaw != null && !activeSessionIdRaw.isBlank()) {
            stringRedisTemplate.delete(SESSION_KEY_PREFIX + activeSessionIdRaw.trim());
        }
        stringRedisTemplate.delete(activeKey);
    }
}
