package com.matra.meals;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.ai.AiProviderException;
import com.matra.ai.AiProviderRouter;
import com.matra.catalog.IngredientCatalog;
import com.matra.inventory.InventoryBatch;
import com.matra.inventory.InventoryBatchRepository;
import com.matra.profile.DietaryPreference;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Duration;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class LeftoverRescueService {

    private static final BigDecimal REMNANT_THRESHOLD_GRAMS = new BigDecimal("60");
    private static final Duration DEFAULT_SESSION_TTL = Duration.ofMinutes(30);
    private static final int EXPIRY_URGENCY_DAYS = 2;

    private final InventoryBatchRepository inventoryBatchRepository;
    private final UserProfileRepository userProfileRepository;
    private final AiProviderRouter aiProviderRouter;
    private final MealMacroVerifier mealMacroVerifier;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public LeftoverRescueService(
            InventoryBatchRepository inventoryBatchRepository,
            UserProfileRepository userProfileRepository,
            AiProviderRouter aiProviderRouter,
            MealMacroVerifier mealMacroVerifier,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper
    ) {
        this.inventoryBatchRepository = inventoryBatchRepository;
        this.userProfileRepository = userProfileRepository;
        this.aiProviderRouter = aiProviderRouter;
        this.mealMacroVerifier = mealMacroVerifier;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public RescueCheckResponse checkAndRescue(UUID userId, UUID sessionId, RescueCheckRequest request) {
        String cacheKey = MealGenerationService.SESSION_KEY_PREFIX + sessionId;
        MealSessionPayload session = loadSession(cacheKey);

        if (!session.userId().equals(userId)) {
            throw new MealSessionAccessDeniedException("You do not have access to this meal session");
        }

        int selectedOptionIndex = request.selectedOptionIndex();
        MealOptionDto selectedOption = resolveSelectedOption(session.options(), selectedOptionIndex);

        List<InventoryBatch> activeBatches = inventoryBatchRepository.findActiveByUserIdOrderByFifo(userId);
        Map<UUID, AggregatedIngredient> projectedInventory = simulatePostMealInventory(activeBatches, selectedOption);

        Map<UUID, AggregatedIngredient> restrictedLeftovers = new LinkedHashMap<>();
        AggregatedIngredient primaryLeftover = null;
        for (AggregatedIngredient item : projectedInventory.values()) {
            if (item.ingredient().isHighProteinPerishable()
                    && item.availableGrams().compareTo(BigDecimal.ZERO) > 0
                    && item.availableGrams().compareTo(REMNANT_THRESHOLD_GRAMS) < 0) {
                restrictedLeftovers.put(item.ingredient().getId(), item);
                if (primaryLeftover == null
                        || item.availableGrams().compareTo(primaryLeftover.availableGrams()) < 0) {
                    primaryLeftover = item;
                }
            }
        }

        if (primaryLeftover == null) {
            updateSession(cacheKey, session.withSelectionAndRescue(selectedOptionIndex, null));
            return new RescueCheckResponse(sessionId, selectedOptionIndex, false, null, null, null);
        }

        DietaryPreference dietaryPreference = userProfileRepository.findById(userId)
                .map(UserProfile::getDietaryPreference)
                .orElse(session.dietaryPreference());

        int remainingCalories = session.remainingBudget() != null
                ? Math.max(0, session.remainingBudget().calories() - selectedOption.macros().calories())
                : 0;

        String systemPrompt = buildRescueSystemPrompt(dietaryPreference);
        String userPrompt = buildRescueUserPrompt(
                dietaryPreference,
                remainingCalories,
                selectedOption.title(),
                restrictedLeftovers
        );

        LlmRescueSideDishResponse llmResponse = aiProviderRouter.callStructured(
                systemPrompt,
                userPrompt,
                LlmRescueSideDishResponse.class
        );
        if (llmResponse == null) {
            throw new AiProviderException("AI provider returned no rescue side dish");
        }

        LlmMealOption rawRescueOption = new LlmMealOption(
                llmResponse.title(),
                llmResponse.prepTimeMinutes(),
                llmResponse.ingredients(),
                llmResponse.untrackedFats(),
                llmResponse.cookingSteps()
        );
        MealOptionDto verified = mealMacroVerifier.verifySingleOption(rawRescueOption, restrictedLeftovers);

        RescueSideDishDto rescueSideDish = new RescueSideDishDto(
                verified.title(),
                verified.prepTimeMinutes(),
                verified.macros(),
                verified.ingredients(),
                verified.untrackedFats(),
                verified.cookingSteps()
        );

        updateSession(cacheKey, session.withSelectionAndRescue(selectedOptionIndex, rescueSideDish));

        return new RescueCheckResponse(
                sessionId,
                selectedOptionIndex,
                true,
                primaryLeftover.ingredient().getCanonicalName(),
                primaryLeftover.availableGrams(),
                rescueSideDish
        );
    }

    private MealSessionPayload loadSession(String cacheKey) {
        String rawJson = stringRedisTemplate.opsForValue().get(cacheKey);
        if (rawJson == null || rawJson.isBlank()) {
            throw new MealSessionNotFoundException("Meal session not found or expired");
        }
        try {
            return objectMapper.readValue(rawJson, MealSessionPayload.class);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to deserialize meal generation session", e);
        }
    }

    private void updateSession(String cacheKey, MealSessionPayload updatedPayload) {
        Long ttlSeconds = stringRedisTemplate.getExpire(cacheKey, TimeUnit.SECONDS);
        Duration ttl = (ttlSeconds != null && ttlSeconds > 0)
                ? Duration.ofSeconds(ttlSeconds)
                : DEFAULT_SESSION_TTL;
        try {
            stringRedisTemplate.opsForValue().set(cacheKey, objectMapper.writeValueAsString(updatedPayload), ttl);
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize updated meal generation session", e);
        }
    }

    private MealOptionDto resolveSelectedOption(List<MealOptionDto> options, int selectedOptionIndex) {
        if (options == null || options.isEmpty()) {
            throw new InvalidMealOptionException("Invalid meal option index: " + selectedOptionIndex);
        }
        for (MealOptionDto option : options) {
            if (option.optionIndex() == selectedOptionIndex) {
                return option;
            }
        }
        if (selectedOptionIndex == 0) {
            return options.get(0);
        }
        throw new InvalidMealOptionException("Invalid meal option index: " + selectedOptionIndex);
    }

    private Map<UUID, AggregatedIngredient> simulatePostMealInventory(
            List<InventoryBatch> activeBatches,
            MealOptionDto selectedOption
    ) {
        Map<UUID, BigDecimal> simulatedBatchRemaining = new LinkedHashMap<>();
        for (InventoryBatch batch : activeBatches) {
            if (batch.getRemainingGrams() != null && batch.getRemainingGrams().compareTo(BigDecimal.ZERO) > 0) {
                simulatedBatchRemaining.put(batch.getId(), batch.getRemainingGrams());
            }
        }

        if (selectedOption.ingredients() != null) {
            for (MealIngredientLine line : selectedOption.ingredients()) {
                if (line == null || line.ingredientId() == null || line.storedGramsToDeduct() == null
                        || line.storedGramsToDeduct().compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }
                BigDecimal toDeduct = line.storedGramsToDeduct();
                for (InventoryBatch batch : activeBatches) {
                    if (!batch.getIngredient().getId().equals(line.ingredientId())) {
                        continue;
                    }
                    BigDecimal batchRemaining = simulatedBatchRemaining.getOrDefault(batch.getId(), BigDecimal.ZERO);
                    if (batchRemaining.compareTo(BigDecimal.ZERO) <= 0) {
                        continue;
                    }
                    BigDecimal deducted = toDeduct.min(batchRemaining);
                    simulatedBatchRemaining.put(batch.getId(), batchRemaining.subtract(deducted));
                    toDeduct = toDeduct.subtract(deducted);
                    if (toDeduct.compareTo(BigDecimal.ZERO) <= 0) {
                        break;
                    }
                }
            }
        }

        LocalDate urgentCutoff = LocalDate.now().plusDays(EXPIRY_URGENCY_DAYS);
        Map<UUID, AggregatedIngredient> projected = new LinkedHashMap<>();
        for (InventoryBatch batch : activeBatches) {
            BigDecimal remaining = simulatedBatchRemaining.getOrDefault(batch.getId(), BigDecimal.ZERO);
            if (remaining.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            IngredientCatalog ingredient = batch.getIngredient();
            UUID ingredientId = ingredient.getId();
            AggregatedIngredient existing = projected.get(ingredientId);
            if (existing == null) {
                LocalDate earliestExpiry = batch.getExpectedExpiryDate();
                projected.put(ingredientId, new AggregatedIngredient(
                        ingredient,
                        remaining,
                        earliestExpiry,
                        !earliestExpiry.isAfter(urgentCutoff)
                ));
            } else {
                projected.put(ingredientId, new AggregatedIngredient(
                        existing.ingredient(),
                        existing.availableGrams().add(remaining),
                        existing.earliestExpiryDate(),
                        existing.expiringWithin48h()
                ));
            }
        }
        return projected;
    }

    private String buildRescueSystemPrompt(DietaryPreference dietaryPreference) {
        return """
                You are Matra's precision leftover-protein rescue chef. Create 1 quick, practical side dish or snack that uses up a small (<60g) high-protein perishable remnant so it does not spoil.

                NON-NEGOTIABLE RULES:
                1. DIETARY LOCK: Strictly obey the user's dietary preference (%s). Never include or suggest ingredients or cooking fats that violate %s.
                2. STRICT LEFTOVER GROUNDING: Use ONLY the leftover high-protein perishable ingredient(s) listed in the user prompt. Every item in `ingredients` MUST use an exact `ingredientId` from that list, and `storedGramsToDeduct` MUST NOT exceed its `availableGrams`.
                3. UNTRACKED KITCHEN BASICS: You may use untracked dry spices, herbs, and seasonings in `cookingSteps`, and minimal untracked cooking fats (`oil`, `ghee`, `butter` — respecting %s) in `untrackedFats` with exact `grams`.
                4. CALORIE BUDGET: Keep the rescue side dish light and within the remaining daily calorie budget.
                5. WEIGHING & DEDUCTION: For each ingredient line, `storedGramsToDeduct` is the raw/stored grams to deduct from inventory.
                """.formatted(dietaryPreference.name(), dietaryPreference.name(), dietaryPreference.name());
    }

    private String buildRescueUserPrompt(
            DietaryPreference dietaryPreference,
            int remainingCalories,
            String selectedMealTitle,
            Map<UUID, AggregatedIngredient> restrictedLeftovers
    ) {
        StringBuilder sb = new StringBuilder();
        sb.append("Selected Main Meal: ").append(selectedMealTitle).append("\n");
        sb.append("Dietary Preference: ").append(dietaryPreference.name()).append("\n");
        sb.append("Remaining Daily Calories After Main Meal: ").append(remainingCalories).append(" kcal\n\n");
        sb.append("Leftover High-Protein Perishable Ingredient(s) (<60g):\n");
        for (AggregatedIngredient item : restrictedLeftovers.values()) {
            IngredientCatalog ing = item.ingredient();
            sb.append("- ingredientId=").append(ing.getId())
                    .append(" | name=\"").append(ing.getCanonicalName()).append("\"")
                    .append(" | dietaryTag=").append(ing.getDietaryTag().name())
                    .append(" | availableGrams=").append(item.availableGrams())
                    .append(" | storageState=").append(ing.getStorageState().name())
                    .append(" | dryToCookedFactor=").append(ing.getDryToCookedFactor())
                    .append("\n");
        }
        return sb.toString();
    }
}
