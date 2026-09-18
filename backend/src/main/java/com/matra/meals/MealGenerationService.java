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
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class MealGenerationService {

    public static final String SESSION_KEY_PREFIX = "matra:meal-session:";
    private static final Duration SESSION_TTL = Duration.ofMinutes(30);
    private static final int EXPIRY_URGENCY_DAYS = 2;
    private static final BigDecimal HUNDRED = new BigDecimal("100");
    private static final BigDecimal FAT_KCAL_PER_GRAM = new BigDecimal("9");

    private final UserProfileRepository userProfileRepository;
    private final DashboardService dashboardService;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final AiProviderRouter aiProviderRouter;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public MealGenerationService(
            UserProfileRepository userProfileRepository,
            DashboardService dashboardService,
            InventoryBatchRepository inventoryBatchRepository,
            AiProviderRouter aiProviderRouter,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper
    ) {
        this.userProfileRepository = userProfileRepository;
        this.dashboardService = dashboardService;
        this.inventoryBatchRepository = inventoryBatchRepository;
        this.aiProviderRouter = aiProviderRouter;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    private record AggregatedIngredient(
            IngredientCatalog ingredient,
            BigDecimal availableGrams,
            LocalDate earliestExpiryDate,
            boolean expiringWithin48h
    ) {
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

        List<MealOptionDto> optionDtos = new ArrayList<>(llmResponse.options().size());
        for (int i = 0; i < llmResponse.options().size(); i++) {
            optionDtos.add(toMealOptionDto(i + 1, llmResponse.options().get(i), inventoryByIngredient));
        }

        UUID sessionId = UUID.randomUUID();
        MealGenerationResponse response = new MealGenerationResponse(
                sessionId,
                request.mealSlot(),
                prioritizeExpiring,
                profile.getDietaryPreference(),
                remainingBudget,
                optionDtos
        );

        cacheSession(sessionId, response);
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

    private MealOptionDto toMealOptionDto(
            int optionIndex,
            LlmMealOption option,
            Map<UUID, AggregatedIngredient> inventoryByIngredient
    ) {
        List<MealIngredientLine> ingredients = option.ingredients() != null ? option.ingredients() : List.of();
        List<CookingFatStep> untrackedFats = option.untrackedFats() != null ? option.untrackedFats() : List.of();
        List<String> cookingSteps = option.cookingSteps() != null ? option.cookingSteps() : List.of();

        BigDecimal totalCalories = BigDecimal.ZERO;
        BigDecimal totalProtein = BigDecimal.ZERO;
        BigDecimal totalCarbs = BigDecimal.ZERO;
        BigDecimal totalFats = BigDecimal.ZERO;
        Set<String> expiringUsed = new LinkedHashSet<>();

        for (MealIngredientLine line : ingredients) {
            if (line.ingredientId() == null || line.storedGramsToDeduct() == null) {
                continue;
            }
            AggregatedIngredient stock = inventoryByIngredient.get(line.ingredientId());
            if (stock == null) {
                continue;
            }
            IngredientCatalog catalog = stock.ingredient();
            BigDecimal factor = line.storedGramsToDeduct().divide(HUNDRED, 6, RoundingMode.HALF_UP);

            totalCalories = totalCalories.add(catalog.getCaloriesPer100g().multiply(factor));
            totalProtein = totalProtein.add(catalog.getProteinPer100g().multiply(factor));
            totalCarbs = totalCarbs.add(catalog.getCarbsPer100g().multiply(factor));
            totalFats = totalFats.add(catalog.getFatsPer100g().multiply(factor));

            if (stock.expiringWithin48h()) {
                expiringUsed.add(catalog.getCanonicalName());
            }
        }

        for (CookingFatStep fat : untrackedFats) {
            if (fat.grams() == null || fat.grams().compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            totalCalories = totalCalories.add(fat.grams().multiply(FAT_KCAL_PER_GRAM));
            totalFats = totalFats.add(fat.grams());
        }

        MacroBreakdown macros = new MacroBreakdown(
                totalCalories.setScale(0, RoundingMode.HALF_UP).intValue(),
                totalProtein.setScale(2, RoundingMode.HALF_UP),
                totalCarbs.setScale(2, RoundingMode.HALF_UP),
                totalFats.setScale(2, RoundingMode.HALF_UP)
        );

        int prepMinutes = option.prepTimeMinutes() != null ? option.prepTimeMinutes() : 15;
        List<String> expiringList = List.copyOf(expiringUsed);

        return new MealOptionDto(
                optionIndex,
                option.title(),
                prepMinutes,
                macros,
                ingredients,
                untrackedFats,
                cookingSteps,
                !expiringList.isEmpty(),
                expiringList
        );
    }

    private void cacheSession(UUID sessionId, MealGenerationResponse response) {
        String cacheKey = SESSION_KEY_PREFIX + sessionId;
        try {
            stringRedisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(response), SESSION_TTL);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize meal generation session", e);
        }
    }
}
