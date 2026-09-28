package com.matra.meals;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.matra.catalog.IngredientCatalog;
import com.matra.dashboard.DashboardService;
import com.matra.dashboard.DashboardSummaryResponse;
import com.matra.dashboard.MacroBreakdown;
import com.matra.grocery.GroceryItem;
import com.matra.grocery.GroceryItemRepository;
import com.matra.grocery.GrocerySource;
import com.matra.inventory.BatchStatus;
import com.matra.inventory.InventoryBatch;
import com.matra.inventory.InventoryBatchRepository;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Service
public class MealConfirmService {

    private static final String UNTRACKED_BASIC = "UNTRACKED_BASIC";
    private static final String DASHBOARD_CACHE_KEY_PREFIX = "matra:daily-macros:";
    private static final int MAX_IDEMPOTENCY_KEY_LENGTH = 64;

    private final MealLogRepository mealLogRepository;
    private final InventoryBatchRepository inventoryBatchRepository;
    private final GroceryItemRepository groceryItemRepository;
    private final DashboardService dashboardService;
    private final StringRedisTemplate stringRedisTemplate;
    private final ObjectMapper objectMapper;

    public MealConfirmService(
            MealLogRepository mealLogRepository,
            InventoryBatchRepository inventoryBatchRepository,
            GroceryItemRepository groceryItemRepository,
            DashboardService dashboardService,
            StringRedisTemplate stringRedisTemplate,
            ObjectMapper objectMapper
    ) {
        this.mealLogRepository = mealLogRepository;
        this.inventoryBatchRepository = inventoryBatchRepository;
        this.groceryItemRepository = groceryItemRepository;
        this.dashboardService = dashboardService;
        this.stringRedisTemplate = stringRedisTemplate;
        this.objectMapper = objectMapper;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MealLogDto confirmMeal(UUID userId, ConfirmMealRequest request, String headerIdempotencyKey) {
        String idempotencyKey = resolveIdempotencyKey(headerIdempotencyKey, request.idempotencyKey());

        Optional<MealLog> existing = mealLogRepository.findByUserIdAndIdempotencyKey(userId, idempotencyKey);
        if (existing.isPresent()) {
            return MealLogDto.from(existing.get(), dashboardService.getSummary(userId));
        }

        String sessionCacheKey = MealGenerationService.SESSION_KEY_PREFIX + request.sessionId();
        MealSessionPayload session = loadSession(sessionCacheKey);

        if (!session.userId().equals(userId)) {
            throw new MealSessionAccessDeniedException("You do not have access to this meal session");
        }

        MealOptionDto selectedOption = resolveSelectedOption(session.options(), request.selectedOptionIndex());
        RescueSideDishDto rescueSideDish = (request.includeRescueSideDish() && session.rescueSideDish() != null)
                ? session.rescueSideDish()
                : null;

        List<PendingIngredientLine> pendingLines = collectPendingLines(selectedOption, rescueSideDish);
        Set<UUID> requiredIngredientIds = collectRequiredIngredientIds(pendingLines);

        Map<UUID, List<InventoryBatch>> batchesByIngredient = new LinkedHashMap<>();
        List<InventoryBatch> lockedBatches = List.of();
        if (!requiredIngredientIds.isEmpty()) {
            lockedBatches = inventoryBatchRepository.findActiveByUserIdAndIngredientIdsForUpdate(
                    userId,
                    requiredIngredientIds
            );
            for (InventoryBatch batch : lockedBatches) {
                batchesByIngredient
                        .computeIfAbsent(batch.getIngredient().getId(), ignored -> new ArrayList<>())
                        .add(batch);
            }
        }

        List<MealLogItem> logItems = new ArrayList<>(pendingLines.size());
        for (PendingIngredientLine pending : pendingLines) {
            MealIngredientLine line = pending.line();
            if (!pending.tracked()) {
                BigDecimal grams = line.storedGramsToDeduct() != null ? line.storedGramsToDeduct() : BigDecimal.ZERO;
                String mode = (line.weighingMode() != null && !line.weighingMode().isBlank())
                        ? line.weighingMode()
                        : UNTRACKED_BASIC;
                logItems.add(new MealLogItem(
                        line.ingredientId(),
                        line.name(),
                        grams,
                        mode,
                        pending.isRescueItem(),
                        List.of()
                ));
                continue;
            }

            List<BatchDeductionRecord> deductions = deductFifo(
                    line,
                    batchesByIngredient.getOrDefault(line.ingredientId(), List.of())
            );
            String mode = (line.weighingMode() != null && !line.weighingMode().isBlank())
                    ? line.weighingMode()
                    : MealMacroVerifier.WEIGH_RAW_DRY;
            logItems.add(new MealLogItem(
                    line.ingredientId(),
                    line.name(),
                    line.storedGramsToDeduct(),
                    mode,
                    pending.isRescueItem(),
                    deductions
            ));
        }

        if (!lockedBatches.isEmpty()) {
            inventoryBatchRepository.saveAll(lockedBatches);
            queueDepletedIngredients(userId, requiredIngredientIds, batchesByIngredient);
        }

        MealLog mealLog = buildMealLog(userId, idempotencyKey, session, selectedOption, rescueSideDish, logItems);
        MealLog savedLog = mealLogRepository.saveAndFlush(mealLog);

        stringRedisTemplate.delete(sessionCacheKey);
        stringRedisTemplate.delete(MealGenerationService.USER_ACTIVE_SESSION_KEY_PREFIX + userId);
        stringRedisTemplate.delete(DASHBOARD_CACHE_KEY_PREFIX + userId + ":" + LocalDate.now());

        DashboardSummaryResponse macroSummary = dashboardService.getSummary(userId);
        return MealLogDto.from(savedLog, macroSummary);
    }

    private String resolveIdempotencyKey(String headerKey, String bodyKey) {
        String raw = (headerKey != null && !headerKey.isBlank()) ? headerKey : bodyKey;
        if (raw == null || raw.isBlank()) {
            throw new MissingIdempotencyKeyException("Idempotency-Key header or idempotencyKey is required");
        }
        String trimmed = raw.trim();
        if (trimmed.length() > MAX_IDEMPOTENCY_KEY_LENGTH) {
            throw new MissingIdempotencyKeyException("Idempotency-Key must not exceed 64 characters");
        }
        return trimmed;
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

    private List<PendingIngredientLine> collectPendingLines(
            MealOptionDto selectedOption,
            RescueSideDishDto rescueSideDish
    ) {
        List<PendingIngredientLine> result = new ArrayList<>();
        if (selectedOption.ingredients() != null) {
            for (MealIngredientLine line : selectedOption.ingredients()) {
                if (line != null) {
                    result.add(new PendingIngredientLine(line, false, isTrackedLine(line)));
                }
            }
        }
        if (rescueSideDish != null && rescueSideDish.ingredients() != null) {
            for (MealIngredientLine line : rescueSideDish.ingredients()) {
                if (line != null) {
                    result.add(new PendingIngredientLine(line, true, isTrackedLine(line)));
                }
            }
        }
        return result;
    }

    private boolean isTrackedLine(MealIngredientLine line) {
        return line.ingredientId() != null
                && !UNTRACKED_BASIC.equalsIgnoreCase(line.weighingMode())
                && line.storedGramsToDeduct() != null
                && line.storedGramsToDeduct().compareTo(BigDecimal.ZERO) > 0;
    }

    private Set<UUID> collectRequiredIngredientIds(List<PendingIngredientLine> pendingLines) {
        Set<UUID> ids = new LinkedHashSet<>();
        for (PendingIngredientLine pending : pendingLines) {
            if (pending.tracked()) {
                ids.add(pending.line().ingredientId());
            }
        }
        return ids;
    }

    private List<BatchDeductionRecord> deductFifo(
            MealIngredientLine line,
            List<InventoryBatch> ingredientBatches
    ) {
        BigDecimal needed = line.storedGramsToDeduct();
        List<BatchDeductionRecord> deductions = new ArrayList<>();

        for (InventoryBatch batch : ingredientBatches) {
            if (needed.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }
            BigDecimal available = batch.getRemainingGrams();
            if (available == null || available.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }
            BigDecimal deducted = needed.min(available);
            BigDecimal newRemaining = available.subtract(deducted);
            batch.setRemainingGrams(newRemaining);
            if (newRemaining.compareTo(BigDecimal.ZERO) == 0) {
                batch.setStatus(BatchStatus.DEPLETED);
            }
            deductions.add(new BatchDeductionRecord(batch.getId(), deducted));
            needed = needed.subtract(deducted);
        }

        if (needed.compareTo(BigDecimal.ZERO) > 0) {
            throw new InsufficientInventoryException(
                    "Insufficient active inventory for ingredient: " + line.name()
            );
        }

        return deductions;
    }

    private void queueDepletedIngredients(
            UUID userId,
            Set<UUID> requiredIngredientIds,
            Map<UUID, List<InventoryBatch>> batchesByIngredient
    ) {
        for (UUID ingredientId : requiredIngredientIds) {
            List<InventoryBatch> batches = batchesByIngredient.getOrDefault(ingredientId, List.of());
            if (batches.isEmpty()) {
                continue;
            }
            boolean anyRemaining = batches.stream()
                    .anyMatch(b -> b.getStatus() == BatchStatus.ACTIVE
                            && b.getRemainingGrams() != null
                            && b.getRemainingGrams().compareTo(BigDecimal.ZERO) > 0);
            if (anyRemaining) {
                continue;
            }
            if (groceryItemRepository.existsByUserIdAndIngredientIdAndIsPurchasedFalse(userId, ingredientId)) {
                continue;
            }
            InventoryBatch lastBatch = batches.get(batches.size() - 1);
            IngredientCatalog ingredient = lastBatch.getIngredient();
            groceryItemRepository.save(new GroceryItem(
                    userId,
                    ingredientId,
                    ingredient.getCanonicalName(),
                    lastBatch.getInitialGrams(),
                    GrocerySource.DEPLETED,
                    ingredient.getDietaryTag(),
                    false
            ));
        }
    }

    private MealLog buildMealLog(
            UUID userId,
            String idempotencyKey,
            MealSessionPayload session,
            MealOptionDto selectedOption,
            RescueSideDishDto rescueSideDish,
            List<MealLogItem> logItems
    ) {
        MacroBreakdown mainMacros = selectedOption.macros() != null ? selectedOption.macros() : MacroBreakdown.zero();
        MacroBreakdown rescueMacros = (rescueSideDish != null && rescueSideDish.macros() != null)
                ? rescueSideDish.macros()
                : MacroBreakdown.zero();

        int totalCalories = mainMacros.calories() + rescueMacros.calories();
        BigDecimal totalProteinG = mainMacros.proteinG().add(rescueMacros.proteinG());
        BigDecimal totalCarbsG = mainMacros.carbsG().add(rescueMacros.carbsG());
        BigDecimal totalFatsG = mainMacros.fatsG().add(rescueMacros.fatsG());

        List<String> cookingSteps = new ArrayList<>();
        if (selectedOption.cookingSteps() != null) {
            cookingSteps.addAll(selectedOption.cookingSteps());
        }
        if (rescueSideDish != null && rescueSideDish.cookingSteps() != null) {
            cookingSteps.addAll(rescueSideDish.cookingSteps());
        }

        MealLog mealLog = new MealLog(
                userId,
                idempotencyKey,
                session.mealSlot(),
                selectedOption.title(),
                rescueSideDish != null ? rescueSideDish.title() : null,
                totalCalories,
                totalProteinG,
                totalCarbsG,
                totalFatsG,
                cookingSteps
        );
        for (MealLogItem item : logItems) {
            mealLog.addItem(item);
        }
        return mealLog;
    }

    private record PendingIngredientLine(
            MealIngredientLine line,
            boolean isRescueItem,
            boolean tracked
    ) {
    }
}
