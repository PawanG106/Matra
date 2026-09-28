package com.matra.meals;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.StorageState;
import com.matra.dashboard.DashboardService;
import com.matra.dashboard.MacroBreakdown;
import com.matra.grocery.DietaryPreferenceViolationException;
import com.matra.inventory.InventoryBatchRepository;
import com.matra.profile.DietaryPreference;
import com.matra.profile.UserProfile;
import com.matra.profile.UserProfileRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

@Service
public class MealHistoryService {

    private static final String UNTRACKED_BASIC = "UNTRACKED_BASIC";
    private static final int DEFAULT_PREP_MINUTES = 15;

    private final MealLogRepository mealLogRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final IngredientCatalogRepository ingredientCatalogRepository;
    private final UserProfileRepository userProfileRepository;
    private final DashboardService dashboardService;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public MealHistoryService(
            MealLogRepository mealLogRepository,
            InventoryBatchRepository inventoryBatchRepository,
            IngredientCatalogRepository ingredientCatalogRepository,
            UserProfileRepository userProfileRepository,
            DashboardService dashboardService,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper
    ) {
        this.mealLogRepository = mealLogRepository;
        this.inventoryBatchRepository = inventoryBatchRepository;
        this.ingredientCatalogRepository = ingredientCatalogRepository;
        this.userProfileRepository = userProfileRepository;
        this.dashboardService = dashboardService;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<MealHistoryItemDto> getHistory(UUID userId) {
        List<MealLog> logs = mealLogRepository.findByUserIdOrderByCookedAtDesc(userId);
        if (logs.isEmpty()) {
            return List.of();
        }

        Map<UUID, BigDecimal> stockByIngredient = loadActiveStockByIngredient(userId);

        List<MealHistoryItemDto> result = new ArrayList<>(logs.size());
        for (MealLog log : logs) {
            List<MissingIngredientDto> missing = evaluateMissingIngredients(log.getItems(), stockByIngredient);
            List<MealLogItemDto> itemDtos = log.getItems().stream()
                    .map(MealLogItemDto::from)
                    .toList();
            List<String> steps = log.getCookingStepsJson() != null
                    ? List.copyOf(log.getCookingStepsJson())
                    : List.of();

            result.add(new MealHistoryItemDto(
                    log.getId(),
                    log.getMealSlot(),
                    log.getTitle(),
                    log.getRescueSideTitle(),
                    log.getCookedAt(),
                    log.getTotalCalories(),
                    log.getTotalProteinG(),
                    log.getTotalCarbsG(),
                    log.getTotalFatsG(),
                    steps,
                    itemDtos,
                    missing.isEmpty(),
                    missing
            ));
        }
        return result;
    }

    @Transactional(readOnly = true)
    public MealGenerationResponse prepareCookAgain(UUID userId, UUID mealLogId) {
        MealLog mealLog = mealLogRepository.findByIdWithItems(mealLogId)
                .orElseThrow(() -> new MealLogNotFoundException("Meal log not found"));

        if (!mealLog.getUserId().equals(userId)) {
            throw new MealLogAccessDeniedException("You do not have access to this meal log");
        }

        Map<UUID, BigDecimal> stockByIngredient = loadActiveStockByIngredient(userId);
        List<MissingIngredientDto> missing = evaluateMissingIngredients(mealLog.getItems(), stockByIngredient);
        if (!missing.isEmpty()) {
            MissingIngredientDto firstMissing = missing.get(0);
            throw new InsufficientInventoryException(
                    "Insufficient active inventory for ingredient: " + firstMissing.ingredientName()
            );
        }

        UserProfile profile = userProfileRepository.findById(userId).orElse(null);
        DietaryPreference dietaryPreference = profile != null && profile.getDietaryPreference() != null
                ? profile.getDietaryPreference()
                : DietaryPreference.NON_VEG;

        Map<UUID, IngredientCatalog> catalogById = loadCatalogMap(mealLog.getItems());
        if (profile != null && profile.getDietaryPreference() != null) {
            enforceDietaryLock(profile.getDietaryPreference(), catalogById);
        }

        MacroBreakdown remainingBudget = dashboardService.getSummary(userId).remaining();

        List<MealIngredientLine> hydratedIngredients = new ArrayList<>(mealLog.getItems().size());
        for (MealLogItem item : mealLog.getItems()) {
            hydratedIngredients.add(toMealIngredientLine(item, catalogById.get(item.getIngredientId())));
        }

        MacroBreakdown macros = new MacroBreakdown(
                mealLog.getTotalCalories(),
                mealLog.getTotalProteinG(),
                mealLog.getTotalCarbsG(),
                mealLog.getTotalFatsG()
        );
        List<String> cookingSteps = mealLog.getCookingStepsJson() != null
                ? List.copyOf(mealLog.getCookingStepsJson())
                : List.of();

        MealOptionDto hydratedOption = new MealOptionDto(
                0,
                mealLog.getTitle(),
                DEFAULT_PREP_MINUTES,
                macros,
                List.copyOf(hydratedIngredients),
                List.of(),
                cookingSteps,
                false,
                List.of()
        );

        UUID sessionId = UUID.randomUUID();
        MealSessionPayload sessionPayload = new MealSessionPayload(
                sessionId,
                userId,
                mealLog.getMealSlot(),
                false,
                dietaryPreference,
                remainingBudget,
                List.of(hydratedOption),
                BigDecimal.ZERO,
                0,
                List.of(),
                null,
                null
        );

        cacheSession(sessionId, sessionPayload);

        return new MealGenerationResponse(
                sessionId,
                mealLog.getMealSlot(),
                false,
                dietaryPreference,
                remainingBudget,
                List.of(hydratedOption),
                BigDecimal.ZERO,
                0,
                List.of()
        );
    }

    private Map<UUID, BigDecimal> loadActiveStockByIngredient(UUID userId) {
        List<InventoryBatchRepository.IngredientStockProjection> rows =
                inventoryBatchRepository.sumActiveRemainingGramsByUserId(userId);
        Map<UUID, BigDecimal> stock = new LinkedHashMap<>(rows.size());
        for (InventoryBatchRepository.IngredientStockProjection row : rows) {
            if (row.getIngredientId() != null && row.getTotalRemainingGrams() != null) {
                stock.put(row.getIngredientId(), row.getTotalRemainingGrams());
            }
        }
        return stock;
    }

    private List<MissingIngredientDto> evaluateMissingIngredients(
            List<MealLogItem> items,
            Map<UUID, BigDecimal> stockByIngredient
    ) {
        if (items == null || items.isEmpty()) {
            return List.of();
        }

        Map<UUID, RequiredIngredient> requiredByIngredient = new LinkedHashMap<>();
        for (MealLogItem item : items) {
            if (!isTrackedItem(item)) {
                continue;
            }
            UUID ingredientId = item.getIngredientId();
            requiredByIngredient.merge(
                    ingredientId,
                    new RequiredIngredient(item.getIngredientName(), item.getGramsUsed()),
                    (existing, added) -> new RequiredIngredient(
                            existing.ingredientName(),
                            existing.requiredGrams().add(added.requiredGrams())
                    )
            );
        }

        List<MissingIngredientDto> missing = new ArrayList<>();
        for (Map.Entry<UUID, RequiredIngredient> entry : requiredByIngredient.entrySet()) {
            UUID ingredientId = entry.getKey();
            RequiredIngredient req = entry.getValue();
            BigDecimal available = stockByIngredient.getOrDefault(ingredientId, BigDecimal.ZERO);
            if (available.compareTo(req.requiredGrams()) < 0) {
                missing.add(new MissingIngredientDto(
                        ingredientId,
                        req.ingredientName(),
                        req.requiredGrams(),
                        available,
                        req.requiredGrams().subtract(available)
                ));
            }
        }
        return List.copyOf(missing);
    }

    private boolean isTrackedItem(MealLogItem item) {
        return item != null
                && item.getIngredientId() != null
                && !UNTRACKED_BASIC.equalsIgnoreCase(item.getWeighingMode())
                && item.getGramsUsed() != null
                && item.getGramsUsed().compareTo(BigDecimal.ZERO) > 0;
    }

    private Map<UUID, IngredientCatalog> loadCatalogMap(List<MealLogItem> items) {
        Set<UUID> ingredientIds = new LinkedHashSet<>();
        for (MealLogItem item : items) {
            if (item != null && item.getIngredientId() != null) {
                ingredientIds.add(item.getIngredientId());
            }
        }
        if (ingredientIds.isEmpty()) {
            return Map.of();
        }
        Map<UUID, IngredientCatalog> map = new LinkedHashMap<>();
        for (IngredientCatalog catalog : ingredientCatalogRepository.findAllById(ingredientIds)) {
            map.put(catalog.getId(), catalog);
        }
        return map;
    }

    private void enforceDietaryLock(
            DietaryPreference preference,
            Map<UUID, IngredientCatalog> catalogById
    ) {
        Set<DietaryPreference> allowedTags = MealMacroVerifier.allowedDietaryTags(preference);
        for (IngredientCatalog catalog : catalogById.values()) {
            if (!allowedTags.contains(catalog.getDietaryTag())) {
                throw new DietaryPreferenceViolationException(
                        "Ingredient '" + catalog.getCanonicalName()
                                + "' violates your " + preference.name() + " dietary preference"
                );
            }
        }
    }

    private MealIngredientLine toMealIngredientLine(MealLogItem item, IngredientCatalog catalog) {
        BigDecimal storedGrams = item.getGramsUsed() != null ? item.getGramsUsed() : BigDecimal.ZERO;
        String weighingMode = (item.getWeighingMode() != null && !item.getWeighingMode().isBlank())
                ? item.getWeighingMode()
                : MealMacroVerifier.WEIGH_RAW_DRY;

        if (item.getIngredientId() == null || UNTRACKED_BASIC.equalsIgnoreCase(weighingMode)) {
            return new MealIngredientLine(
                    item.getIngredientId(),
                    item.getIngredientName(),
                    storedGrams,
                    storedGrams,
                    weighingMode
            );
        }

        boolean isDryWithExpansion = catalog != null
                && catalog.getStorageState() == StorageState.DRY
                && catalog.getDryToCookedFactor() != null
                && catalog.getDryToCookedFactor().compareTo(BigDecimal.ONE) > 0;

        if (!isDryWithExpansion) {
            return new MealIngredientLine(
                    item.getIngredientId(),
                    item.getIngredientName(),
                    storedGrams,
                    storedGrams,
                    weighingMode,
                    weighingMode,
                    null
            );
        }

        BigDecimal expectedCookedGrams = storedGrams
                .multiply(catalog.getDryToCookedFactor())
                .setScale(0, RoundingMode.HALF_UP);
        BigDecimal displayGrams = MealMacroVerifier.WEIGH_AFTER_SOAK_BOIL.equalsIgnoreCase(weighingMode)
                ? expectedCookedGrams
                : storedGrams;

        return new MealIngredientLine(
                item.getIngredientId(),
                item.getIngredientName(),
                storedGrams,
                displayGrams,
                weighingMode,
                weighingMode,
                expectedCookedGrams
        );
    }

    private void cacheSession(UUID sessionId, MealSessionPayload payload) {
        String key = MealGenerationService.SESSION_KEY_PREFIX + sessionId;
        try {
            stringRedisTemplate.opsForValue().set(
                    key,
                    objectMapper.writeValueAsString(payload),
                    MealGenerationService.SESSION_TTL
            );
            stringRedisTemplate.opsForValue().set(
                    MealGenerationService.USER_ACTIVE_SESSION_KEY_PREFIX + payload.userId(),
                    sessionId.toString(),
                    MealGenerationService.SESSION_TTL
            );
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Failed to serialize cook-again meal session", e);
        }
    }

    private record RequiredIngredient(
            String ingredientName,
            BigDecimal requiredGrams
    ) {
    }
}
