package com.matra.inventory;

import com.matra.catalog.IngredientCatalog;
import com.matra.catalog.IngredientCatalogRepository;
import com.matra.catalog.IngredientNotFoundException;
import com.matra.catalog.StorageLocation;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class InventoryService {

    private final InventoryBatchRepository inventoryBatchRepository;
    private final IngredientCatalogRepository ingredientCatalogRepository;

    public InventoryService(
            InventoryBatchRepository inventoryBatchRepository,
            IngredientCatalogRepository ingredientCatalogRepository
    ) {
        this.inventoryBatchRepository = inventoryBatchRepository;
        this.ingredientCatalogRepository = ingredientCatalogRepository;
    }

    private record GroupKey(StorageLocation storageLocation, UUID ingredientId) {
    }

    @Transactional(readOnly = true)
    public InventoryResponse getInventory(UUID userId) {
        LocalDate today = LocalDate.now();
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

        for (List<InventoryBatch> groupBatches : grouped.values()) {
            InventoryBatch earliest = groupBatches.get(0);
            IngredientCatalog ingredient = earliest.getIngredient();

            BigDecimal totalRemainingGrams = BigDecimal.ZERO;
            List<InventoryBatchDto> batchDtos = new ArrayList<>(groupBatches.size());
            for (int i = 0; i < groupBatches.size(); i++) {
                InventoryBatch batch = groupBatches.get(i);
                totalRemainingGrams = totalRemainingGrams.add(batch.getRemainingGrams());
                long daysUntilExpiry = ChronoUnit.DAYS.between(today, batch.getExpectedExpiryDate());
                batchDtos.add(toBatchDto(batch, daysUntilExpiry, i + 1));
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

        return new InventoryResponse(zones, counts);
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
