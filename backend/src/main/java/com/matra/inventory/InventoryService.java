package com.matra.inventory;

import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.IngredientNotFoundException;
import com.matra.catalog.StorageLocation;
import com.matra.grocery.GroceryItem;
import com.matra.grocery.GroceryItemRepository;
import com.matra.grocery.GrocerySource;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class InventoryService {

    private static final int URGENT_EXPIRY_DAYS = 2;

    private final InventoryBatchRepository inventoryBatchRepository;
    private final IngredientCatalogRepository ingredientCatalogRepository;
    private final GroceryItemRepository groceryItemRepository;

    public InventoryService(
            InventoryBatchRepository inventoryBatchRepository,
            IngredientCatalogRepository ingredientCatalogRepository,
            GroceryItemRepository groceryItemRepository
    ) {
        this.inventoryBatchRepository = inventoryBatchRepository;
        this.ingredientCatalogRepository = ingredientCatalogRepository;
        this.groceryItemRepository = groceryItemRepository;
    }

    private record GroupKey(StorageLocation storageLocation, UUID ingredientId) {
    }

    @Transactional(readOnly = true)
    public InventoryResponse getInventory(UUID userId) {
        LocalDate today = LocalDate.now();
        LocalDate urgentCutoff = today.plusDays(URGENT_EXPIRY_DAYS);
        List<InventoryBatch> activeBatches = inventoryBatchRepository.findActiveByUserIdOrderByFifo(userId);

        Map<GroupKey, List<InventoryBatch>> grouped = new LinkedHashMap<>();
        for (InventoryBatch batch : activeBatches) {
            GroupKey key = new GroupKey(batch.getStorageLocation(), batch.getIngredient().getId());
            grouped.computeIfAbsent(key, ignored -> new ArrayList<>()).add(batch);
        }

        Map<StorageLocation, List<InventoryItemGroupDto>> zones = new EnumMap<>(StorageLocation.class);
        for (StorageLocation location : StorageLocation.values()) {
            zones.put(location, new ArrayList<>());
        }

        Map<UUID, InventoryBatchDto> dtoByBatchId = new HashMap<>(activeBatches.size());

        for (List<InventoryBatch> groupBatches : grouped.values()) {
            InventoryBatch earliest = groupBatches.get(0);
            IngredientCatalog ingredient = earliest.getIngredient();

            BigDecimal totalRemainingGrams = BigDecimal.ZERO;
            List<InventoryBatchDto> batchDtos = new ArrayList<>(groupBatches.size());
            for (int i = 0; i < groupBatches.size(); i++) {
                InventoryBatch batch = groupBatches.get(i);
                totalRemainingGrams = totalRemainingGrams.add(batch.getRemainingGrams());
                long daysUntilExpiry = ChronoUnit.DAYS.between(today, batch.getExpectedExpiryDate());
                InventoryBatchDto dto = toBatchDto(batch, daysUntilExpiry, i + 1);
                batchDtos.add(dto);
                dtoByBatchId.put(batch.getId(), dto);
            }

            LocalDate earliestExpiryDate = earliest.getExpectedExpiryDate();
            long earliestDaysUntilExpiry = ChronoUnit.DAYS.between(today, earliestExpiryDate);

            InventoryItemGroupDto groupDto = new InventoryItemGroupDto(
                    ingredient.getId(),
                    ingredient.getCanonicalName(),
                    ingredient.getStorageState(),
                    earliest.getStorageLocation(),
                    ingredient.isHighProteinPerishable(),
                    ingredient.getDryToCookedFactor(),
                    ingredient.getDietaryTag(),
                    totalRemainingGrams,
                    earliestExpiryDate,
                    earliestDaysUntilExpiry,
                    batchDtos
            );

            zones.get(earliest.getStorageLocation()).add(groupDto);
        }

        Map<StorageLocation, Integer> counts = new EnumMap<>(StorageLocation.class);
        for (StorageLocation location : StorageLocation.values()) {
            counts.put(location, zones.get(location).size());
        }

        List<InventoryBatchDto> urgentExpiringBatches = new ArrayList<>();
        for (InventoryBatch batch : activeBatches) {
            if (!batch.getExpectedExpiryDate().isAfter(urgentCutoff)) {
                urgentExpiringBatches.add(dtoByBatchId.get(batch.getId()));
            }
        }

        return new InventoryResponse(zones, counts, urgentExpiringBatches);
    }

    @Transactional
    public InventoryBatchDto addBatch(UUID userId, AddInventoryBatchRequest req) {
        IngredientCatalog ingredient = ingredientCatalogRepository.findById(req.ingredientId())
                .orElseThrow(() -> new IngredientNotFoundException(req.ingredientId()));

        StorageLocation resolvedLocation = req.storageLocation() != null
                ? req.storageLocation()
                : ingredient.getDefaultStorageLocation();

        LocalDate resolvedPurchaseDate = req.purchaseDate() != null
                ? req.purchaseDate()
                : LocalDate.now();

        LocalDate resolvedExpiryDate = req.expectedExpiryDate() != null
                ? req.expectedExpiryDate()
                : resolvedPurchaseDate.plusDays(ingredient.getDefaultShelfLifeDays());

        InventoryBatch batch = new InventoryBatch(
                userId,
                ingredient,
                resolvedLocation,
                req.grams(),
                req.grams(),
                resolvedPurchaseDate,
                resolvedExpiryDate,
                BatchStatus.ACTIVE
        );

        InventoryBatch saved = inventoryBatchRepository.saveAndFlush(batch);
        long daysUntilExpiry = ChronoUnit.DAYS.between(LocalDate.now(), saved.getExpectedExpiryDate());
        return toBatchDto(saved, daysUntilExpiry, 1);
    }

    @Transactional
    public InventoryBatchDto updateBatchGrams(UUID userId, UUID batchId, BigDecimal remainingGrams) {
        InventoryBatch batch = loadOwnedActiveBatch(userId, batchId);

        batch.setRemainingGrams(remainingGrams);
        if (remainingGrams.compareTo(BigDecimal.ZERO) == 0) {
            batch.setStatus(BatchStatus.DEPLETED);
            queueGroceryItem(userId, batch, GrocerySource.DEPLETED);
        }

        InventoryBatch saved = inventoryBatchRepository.saveAndFlush(batch);
        long daysUntilExpiry = ChronoUnit.DAYS.between(LocalDate.now(), saved.getExpectedExpiryDate());
        return toBatchDto(saved, daysUntilExpiry, 1);
    }

    @Transactional
    public InventoryBatchDto discardBatch(UUID userId, UUID batchId) {
        InventoryBatch batch = loadOwnedActiveBatch(userId, batchId);

        batch.setStatus(BatchStatus.DISCARDED);
        batch.setRemainingGrams(BigDecimal.ZERO);
        queueGroceryItem(userId, batch, GrocerySource.DISCARDED);

        InventoryBatch saved = inventoryBatchRepository.saveAndFlush(batch);
        long daysUntilExpiry = ChronoUnit.DAYS.between(LocalDate.now(), saved.getExpectedExpiryDate());
        return toBatchDto(saved, daysUntilExpiry, 1);
    }

    private InventoryBatch loadOwnedActiveBatch(UUID userId, UUID batchId) {
        InventoryBatch batch = inventoryBatchRepository.findByIdWithIngredient(batchId)
                .orElseThrow(() -> new InventoryBatchNotFoundException(batchId));

        if (!batch.getUserId().equals(userId)) {
            throw new InventoryAccessDeniedException(batchId);
        }

        if (batch.getStatus() != BatchStatus.ACTIVE) {
            throw new InvalidBatchStateException(batchId, batch.getStatus());
        }

        return batch;
    }

    private void queueGroceryItem(UUID userId, InventoryBatch batch, GrocerySource source) {
        IngredientCatalog ingredient = batch.getIngredient();
        GroceryItem item = new GroceryItem(
                userId,
                ingredient.getId(),
                ingredient.getCanonicalName(),
                batch.getInitialGrams(),
                source,
                ingredient.getDietaryTag(),
                false
        );
        groceryItemRepository.saveAndFlush(item);
    }

    private InventoryBatchDto toBatchDto(InventoryBatch batch, long daysUntilExpiry, int fifoPriorityOrder) {
        return new InventoryBatchDto(
                batch.getId(),
                batch.getIngredient().getId(),
                batch.getIngredient().getCanonicalName(),
                batch.getStorageLocation(),
                batch.getInitialGrams(),
                batch.getRemainingGrams(),
                batch.getPurchaseDate(),
                batch.getExpectedExpiryDate(),
                daysUntilExpiry,
                fifoPriorityOrder,
                batch.getStatus()
        );
    }
}
