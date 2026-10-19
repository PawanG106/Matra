package com.matra.catalog;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CatalogServiceTest {

    @Mock
    private CatalogItemRepository catalogItemRepository;

    @Mock
    private AiCatalogEnrichmentClient aiCatalogEnrichmentClient;

    @Mock
    private PlatformTransactionManager transactionManager;

    private CatalogService catalogService;

    @BeforeEach
    void setUp() {
        lenient().when(transactionManager.getTransaction(any(TransactionDefinition.class)))
                .thenReturn(new SimpleTransactionStatus());
        catalogService = new CatalogService(catalogItemRepository, aiCatalogEnrichmentClient, transactionManager);
    }

    @Test
    void cacheHitReturnsExistingCatalogItemWithoutCallingAi() {
        CatalogItem existing = new CatalogItem(
                "Red Onion",
                "red onion",
                ItemCategory.PRODUCE,
                MeasurementUnit.GRAMS,
                14,
                true
        );
        when(catalogItemRepository.findByNormalizedName("red onion")).thenReturn(Optional.of(existing));

        CatalogItem result = catalogService.getOrCreateCatalogItem("  Red   Onion  ");

        assertThat(result).isSameAs(existing);
        verifyNoInteractions(aiCatalogEnrichmentClient);
        verify(catalogItemRepository, never()).saveAndFlush(any());
    }

    @Test
    void cacheMissEnrichesViaAiAndSavesToCatalog() {
        when(catalogItemRepository.findByNormalizedName("avocado")).thenReturn(Optional.empty());
        when(aiCatalogEnrichmentClient.enrich("avocado")).thenReturn(new AiCatalogEnrichmentResult(
                true,
                "Avocado",
                "avocado",
                ItemCategory.PRODUCE,
                MeasurementUnit.PIECES,
                5
        ));
        when(catalogItemRepository.saveAndFlush(any(CatalogItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CatalogItem result = catalogService.getOrCreateCatalogItem("avocado");

        assertThat(result.getDisplayName()).isEqualTo("Avocado");
        assertThat(result.getNormalizedName()).isEqualTo("avocado");
        assertThat(result.getCategory()).isEqualTo(ItemCategory.PRODUCE);
        assertThat(result.getDefaultUnit()).isEqualTo(MeasurementUnit.PIECES);
        assertThat(result.getAvgShelfLifeDays()).isEqualTo(5);
        assertThat(result.isAiEnriched()).isTrue();
        verify(catalogItemRepository).saveAndFlush(any(CatalogItem.class));
    }

    @Test
    void semanticDeduplicationLinksToExistingCanonicalRecord() {
        CatalogItem existingTomato = new CatalogItem(
                "Tomato",
                "tomato",
                ItemCategory.PRODUCE,
                MeasurementUnit.GRAMS,
                7,
                true
        );
        when(catalogItemRepository.findByNormalizedName("tomatoes")).thenReturn(Optional.empty());
        when(aiCatalogEnrichmentClient.enrich("tomatoes")).thenReturn(new AiCatalogEnrichmentResult(
                true,
                "Tomato",
                "tomato",
                ItemCategory.PRODUCE,
                MeasurementUnit.GRAMS,
                7
        ));
        when(catalogItemRepository.findByNormalizedName("tomato")).thenReturn(Optional.of(existingTomato));

        CatalogItem result = catalogService.getOrCreateCatalogItem("tomatoes");

        assertThat(result).isSameAs(existingTomato);
        verify(catalogItemRepository, never()).saveAndFlush(any());
    }

    @Test
    void garbageInputRejectedWithoutSaving() {
        when(catalogItemRepository.findByNormalizedName("laptop")).thenReturn(Optional.empty());
        when(aiCatalogEnrichmentClient.enrich("laptop")).thenReturn(new AiCatalogEnrichmentResult(
                false,
                "Laptop",
                "laptop",
                ItemCategory.OTHER,
                MeasurementUnit.PIECES,
                0
        ));

        assertThatThrownBy(() -> catalogService.getOrCreateCatalogItem("laptop"))
                .isInstanceOf(InvalidCatalogItemException.class)
                .hasMessageContaining("not a valid food or pantry item");

        verify(catalogItemRepository, never()).saveAndFlush(any());
    }

    @Test
    void concurrentDuplicateInsertRecoversByRefetchingWinningRecord() {
        CatalogItem winner = new CatalogItem(
                "Avocado",
                "avocado",
                ItemCategory.PRODUCE,
                MeasurementUnit.PIECES,
                5,
                true
        );
        when(catalogItemRepository.findByNormalizedName("avocado"))
                .thenReturn(Optional.empty(), Optional.empty(), Optional.of(winner));
        when(aiCatalogEnrichmentClient.enrich("avocado")).thenReturn(new AiCatalogEnrichmentResult(
                true,
                "Avocado",
                "avocado",
                ItemCategory.PRODUCE,
                MeasurementUnit.PIECES,
                5
        ));
        when(catalogItemRepository.saveAndFlush(any(CatalogItem.class)))
                .thenThrow(new DataIntegrityViolationException("duplicate key value violates unique constraint"));

        CatalogItem result = catalogService.getOrCreateCatalogItem("avocado");

        assertThat(result).isSameAs(winner);
        verify(catalogItemRepository).saveAndFlush(any(CatalogItem.class));
    }

    @Test
    void aiFailureFallsBackGracefullyToUncategorizedItem() {
        when(catalogItemRepository.findByNormalizedName("paneer")).thenReturn(Optional.empty());
        when(aiCatalogEnrichmentClient.enrich("paneer"))
                .thenThrow(new AiCatalogEnrichmentException("Read timed out"));
        when(catalogItemRepository.saveAndFlush(any(CatalogItem.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        CatalogItem result = catalogService.getOrCreateCatalogItem("paneer");

        assertThat(result.getDisplayName()).isEqualTo("Paneer");
        assertThat(result.getNormalizedName()).isEqualTo("paneer");
        assertThat(result.getCategory()).isEqualTo(ItemCategory.OTHER);
        assertThat(result.isAiEnriched()).isFalse();
    }
}
