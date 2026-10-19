package com.matra.pantry;

import com.matra.catalog.CatalogItem;
import com.matra.catalog.CatalogService;
import com.matra.catalog.MeasurementUnit;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class PantryService {

    private final PantryItemRepository pantryItemRepository;
    private final CatalogService catalogService;

    public PantryService(PantryItemRepository pantryItemRepository, CatalogService catalogService) {
        this.pantryItemRepository = pantryItemRepository;
        this.catalogService = catalogService;
    }

    @Transactional(readOnly = true)
    public List<PantryItemDto> getItems(UUID userId) {
        return pantryItemRepository.findByUserIdWithCatalog(userId).stream()
                .map(PantryItemDto::from)
                .toList();
    }

    @Transactional
    public PantryItemDto addItem(UUID userId, AddPantryItemRequest request) {
        CatalogItem catalogItem = catalogService.getOrCreateCatalogItem(request.itemName());

        MeasurementUnit resolvedUnit = request.unit() != null
                ? request.unit()
                : catalogItem.getDefaultUnit();

        LocalDate resolvedExpiry = request.expiryDate();
        if (resolvedExpiry == null && catalogItem.getAvgShelfLifeDays() != null) {
            resolvedExpiry = LocalDate.now().plusDays(catalogItem.getAvgShelfLifeDays());
        }

        PantryItem saved = pantryItemRepository.saveAndFlush(new PantryItem(
                userId,
                catalogItem,
                request.quantity(),
                resolvedUnit,
                resolvedExpiry
        ));
        return PantryItemDto.from(saved);
    }
}
