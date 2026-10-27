import { useEffect, useId, useRef, useState, type KeyboardEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Check, Loader2, Search, Sparkles, X } from 'lucide-react';
import {
  apiClient,
  ApiError,
  type DietaryPreference,
  type IngredientCatalogItem,
  type StorageLocation,
  type StorageState,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';

export interface IngredientAutocompleteProps {
  onSelect: (item: IngredientCatalogItem) => void;
  selectedIngredient?: IngredientCatalogItem | null;
  dietaryFilter?: DietaryPreference;
  placeholder?: string;
  label?: string;
  disabled?: boolean;
  id?: string;
}

const STORAGE_STATE_LABELS: Record<StorageState, string> = {
  RAW: 'Raw',
  DRY: 'Dry',
  COOKED: 'Cooked',
};

const STORAGE_LOCATION_LABELS: Record<StorageLocation, string> = {
  FRIDGE: 'Fridge',
  FREEZER: 'Freezer',
  PANTRY: 'Pantry',
};

function formatMacroValue(value: number): string {
  const rounded = Math.round(value * 10) / 10;
  return Number.isInteger(rounded) ? String(rounded) : rounded.toFixed(1);
}

function normalizeBaseName(name: string): string {
  return name
    .replace(/\s*\([^)]*\)/g, '')
    .trim()
    .replace(/\s+/g, ' ')
    .toLowerCase();
}

function hasExactOrBaseMatch(results: IngredientCatalogItem[], query: string): boolean {
  const normalizedQuery = query.trim().replace(/\s+/g, ' ').toLowerCase();
  const normalizedBaseQuery = normalizeBaseName(query);
  if (!normalizedQuery) return false;

  return results.some((item) => {
    const canonical = item.canonicalName.trim().replace(/\s+/g, ' ').toLowerCase();
    const base = normalizeBaseName(item.canonicalName);
    return canonical === normalizedQuery || base === normalizedQuery || base === normalizedBaseQuery;
  });
}

export function IngredientAutocomplete({
  onSelect,
  selectedIngredient = null,
  dietaryFilter,
  placeholder = 'Search ingredients (e.g. paneer, chicken breast, oats)...',
  label = 'Ingredient',
  disabled = false,
  id,
}: IngredientAutocompleteProps) {
  const generatedId = useId();
  const inputId = id ?? `ingredient-autocomplete-${generatedId}`;
  const listboxId = `${inputId}-listbox`;

  const queryClient = useQueryClient();

  const containerRef = useRef<HTMLDivElement>(null);
  const inputRef = useRef<HTMLInputElement>(null);
  const optionRefs = useRef<Array<HTMLLIElement | null>>([]);

  const [inputValue, setInputValue] = useState<string>(
    selectedIngredient?.canonicalName ?? '',
  );
  const [debouncedQuery, setDebouncedQuery] = useState<string>(
    selectedIngredient?.canonicalName ?? '',
  );
  const [isOpen, setIsOpen] = useState(false);
  const [activeIndex, setActiveIndex] = useState(-1);

  // Sync external selectedIngredient changes (including parent reset to null)
  useEffect(() => {
    const nextName = selectedIngredient?.canonicalName ?? '';
    setInputValue(nextName);
    setDebouncedQuery(nextName);
  }, [selectedIngredient]);

  // Debounce search input by 250ms
  useEffect(() => {
    const timer = window.setTimeout(() => {
      setDebouncedQuery(inputValue.trim());
    }, 250);

    return () => window.clearTimeout(timer);
  }, [inputValue]);

  // Close listbox on outside click
  useEffect(() => {
    function handleOutsideMouseDown(event: MouseEvent) {
      if (containerRef.current && !containerRef.current.contains(event.target as Node)) {
        setIsOpen(false);
        setActiveIndex(-1);
      }
    }

    document.addEventListener('mousedown', handleOutsideMouseDown);
    return () => document.removeEventListener('mousedown', handleOutsideMouseDown);
  }, []);

  const trimmedQuery = debouncedQuery.trim();
  const hasSearchQuery = trimmedQuery.length > 0;
  const canEnrichQuery = trimmedQuery.length >= 2;
  const isSelectedMatchingQuery =
    selectedIngredient != null &&
    selectedIngredient.canonicalName.trim().toLowerCase() === trimmedQuery.toLowerCase();

  const {
    data: results = [],
    isLoading,
    isFetching,
    isError,
  } = useQuery({
    queryKey: queryKeys.ingredients.search(trimmedQuery, dietaryFilter),
    queryFn: () => apiClient.ingredients.search(trimmedQuery, dietaryFilter),
    enabled: isOpen && hasSearchQuery && !disabled,
    staleTime: 60_000,
  });

  const enrichMutation = useMutation({
    mutationFn: (name: string) => apiClient.ingredients.enrichWithAi(name),
    onSuccess: async (createdItem) => {
      handleSelectItem(createdItem);
      await queryClient.invalidateQueries({ queryKey: queryKeys.ingredients.all });
    },
  });

  // Reset active highlight when result list changes
  useEffect(() => {
    if (!isOpen || results.length === 0) {
      setActiveIndex(-1);
      return;
    }
    setActiveIndex(0);
  }, [isOpen, results]);

  // Keep keyboard-highlighted option scrolled into view
  useEffect(() => {
    if (activeIndex >= 0) {
      optionRefs.current[activeIndex]?.scrollIntoView({ block: 'nearest' });
    }
  }, [activeIndex]);

  function handleSelectItem(item: IngredientCatalogItem) {
    enrichMutation.reset();
    setInputValue(item.canonicalName);
    setDebouncedQuery(item.canonicalName);
    setIsOpen(false);
    setActiveIndex(-1);
    onSelect(item);
  }

  function handleClear() {
    enrichMutation.reset();
    setInputValue('');
    setDebouncedQuery('');
    setActiveIndex(-1);
    setIsOpen(true);
    inputRef.current?.focus();
  }

  function handleEnrichWithAi() {
    if (!canEnrichQuery || enrichMutation.isPending || disabled) return;
    enrichMutation.mutate(trimmedQuery);
  }

  function handleKeyDown(event: KeyboardEvent<HTMLInputElement>) {
    if (disabled) return;

    switch (event.key) {
      case 'ArrowDown': {
        event.preventDefault();
        if (!isOpen) {
          setIsOpen(true);
          return;
        }
        if (results.length > 0) {
          setActiveIndex((prev) => (prev + 1) % results.length);
        }
        break;
      }
      case 'ArrowUp': {
        event.preventDefault();
        if (!isOpen) {
          setIsOpen(true);
          return;
        }
        if (results.length > 0) {
          setActiveIndex((prev) => (prev <= 0 ? results.length - 1 : prev - 1));
        }
        break;
      }
      case 'Enter': {
        if (isOpen && activeIndex >= 0 && results[activeIndex]) {
          event.preventDefault();
          handleSelectItem(results[activeIndex]);
        }
        break;
      }
      case 'Escape': {
        if (isOpen) {
          event.preventDefault();
          setIsOpen(false);
          setActiveIndex(-1);
        }
        break;
      }
      default:
        break;
    }
  }

  const activeDescendantId =
    isOpen && activeIndex >= 0 && results[activeIndex]
      ? `${inputId}-option-${results[activeIndex].id}`
      : undefined;

  const enrichErrorMessage =
    enrichMutation.error instanceof ApiError
      ? enrichMutation.error.message
      : enrichMutation.isError
        ? 'Could not generate ingredient via AI. Please try again.'
        : null;

  const shouldShowAiEnrich =
    canEnrichQuery &&
    !isLoading &&
    !isFetching &&
    !isError &&
    !isSelectedMatchingQuery &&
    !hasExactOrBaseMatch(results, trimmedQuery);

  function renderAiEnrichSection() {
    return (
      <div className="space-y-1.5">
        <button
          type="button"
          onMouseDown={(event) => {
            event.preventDefault();
          }}
          onClick={handleEnrichWithAi}
          disabled={enrichMutation.isPending}
          className="flex w-full items-center gap-2 rounded-[var(--radius-md)] border border-[var(--brand-primary-border)] bg-[var(--brand-primary-tint)] px-3 py-2.5 text-left text-xs font-medium text-[var(--brand-primary)] transition-colors hover:bg-[var(--brand-primary-tint-hover)] disabled:cursor-not-allowed disabled:opacity-70"
        >
          {enrichMutation.isPending ? (
            <>
              <Loader2
                aria-hidden="true"
                className="h-4 w-4 shrink-0 animate-spin text-[var(--brand-primary)]"
              />
              <span>Estimating macros &amp; shelf life...</span>
            </>
          ) : (
            <span>✨ Generate &ldquo;{trimmedQuery}&rdquo; nutrition &amp; storage via AI</span>
          )}
        </button>

        {enrichErrorMessage ? (
          <div
            role="alert"
            className="rounded-[var(--radius-md)] border border-[var(--status-urgent-border)] bg-[var(--status-urgent-bg)] px-3 py-2 text-xs text-[var(--status-urgent-text)]"
          >
            {enrichErrorMessage}
          </div>
        ) : null}
      </div>
    );
  }

  return (
    <div ref={containerRef} className="relative w-full">
      {label ? (
        <label
          htmlFor={inputId}
          className="mb-1.5 block text-sm font-medium text-[var(--text-primary)]"
        >
          {label}
        </label>
      ) : null}

      <div className="relative">
        <Search
          aria-hidden="true"
          className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-[var(--text-muted)]"
        />

        <input
          ref={inputRef}
          id={inputId}
          type="text"
          role="combobox"
          aria-autocomplete="list"
          aria-expanded={isOpen}
          aria-controls={listboxId}
          aria-activedescendant={activeDescendantId}
          disabled={disabled}
          value={inputValue}
          placeholder={placeholder}
          onFocus={() => {
            if (!disabled) setIsOpen(true);
          }}
          onChange={(event) => {
            if (enrichMutation.isError) {
              enrichMutation.reset();
            }
            setInputValue(event.target.value);
            if (!isOpen) setIsOpen(true);
          }}
          onKeyDown={handleKeyDown}
          className="w-full rounded-[var(--radius-md)] border border-[var(--border-subtle)] bg-[var(--bg-surface)] py-2.5 pl-9 pr-9 text-sm text-[var(--text-primary)] placeholder:text-[var(--text-muted)] transition-colors focus:border-[var(--border-focus)] focus:outline-none focus:ring-2 focus:ring-[var(--brand-primary-tint)] disabled:cursor-not-allowed disabled:bg-[var(--bg-surface-muted)] disabled:text-[var(--text-muted)]"
        />

        <div className="absolute right-2.5 top-1/2 flex -translate-y-1/2 items-center gap-1">
          {isOpen && hasSearchQuery && (isLoading || isFetching) ? (
            <Loader2
              aria-hidden="true"
              className="h-4 w-4 animate-spin text-[var(--brand-primary)]"
            />
          ) : inputValue && !disabled ? (
            <button
              type="button"
              onClick={handleClear}
              aria-label="Clear ingredient search"
              className="rounded-[var(--radius-xs)] p-0.5 text-[var(--text-muted)] transition-colors hover:bg-[var(--bg-surface-subtle)] hover:text-[var(--text-primary)]"
            >
              <X className="h-4 w-4" />
            </button>
          ) : null}
        </div>
      </div>

      {isOpen && !disabled ? (
        <div
          id={listboxId}
          role="listbox"
          aria-label={label || 'Ingredient search results'}
          className="absolute z-50 mt-1.5 max-h-80 w-full overflow-y-auto rounded-[var(--radius-lg)] border border-[var(--border-subtle)] bg-[var(--bg-surface)] p-1.5 shadow-[var(--shadow-drawer)]"
        >
          {!hasSearchQuery ? (
            <div className="px-3 py-4 text-center text-xs text-[var(--text-secondary)]">
              Type an ingredient name to search the catalog.
            </div>
          ) : isLoading ? (
            <div className="flex items-center justify-center gap-2 px-3 py-4 text-xs text-[var(--text-secondary)]">
              <Loader2 className="h-4 w-4 animate-spin text-[var(--brand-primary)]" />
              <span>Searching ingredients...</span>
            </div>
          ) : isError ? (
            <div className="rounded-[var(--radius-md)] bg-[var(--status-urgent-bg)] px-3 py-3 text-xs text-[var(--status-urgent-text)]">
              Could not load ingredient matches. Please try again.
            </div>
          ) : results.length === 0 ? (
            <div className="space-y-2 p-2">
              <div className="px-2 py-2 text-center text-xs text-[var(--text-secondary)]">
                No ingredients found for &ldquo;{trimmedQuery}&rdquo;.
              </div>
              {shouldShowAiEnrich ? renderAiEnrichSection() : null}
            </div>
          ) : (
            <div>
              <ul className="space-y-1">
                {results.map((item, index) => {
                  const optionId = `${inputId}-option-${item.id}`;
                  const isActive = index === activeIndex;
                  const isSelected = selectedIngredient?.id === item.id;
                  const proteinText = `${formatMacroValue(item.per100gMacros.proteinG)}g P`;
                  const caloriesText = `${Math.round(item.per100gMacros.calories)} kcal`;

                  return (
                    <li
                      key={item.id}
                      ref={(el) => {
                        optionRefs.current[index] = el;
                      }}
                      id={optionId}
                      role="option"
                      aria-selected={isSelected}
                      onMouseEnter={() => setActiveIndex(index)}
                      onMouseDown={(event) => {
                        // Prevent input blur before selection completes
                        event.preventDefault();
                        handleSelectItem(item);
                      }}
                      className={`cursor-pointer rounded-[var(--radius-md)] px-3 py-2.5 transition-colors ${
                        isActive
                          ? 'bg-[var(--brand-primary-tint)]'
                          : 'hover:bg-[var(--bg-surface-muted)]'
                      }`}
                    >
                      <div className="flex items-start justify-between gap-2">
                        <div className="min-w-0 flex-1">
                          <div className="flex items-center gap-1.5">
                            <span className="truncate text-sm font-medium text-[var(--text-primary)]">
                              {item.canonicalName}
                            </span>
                            {isSelected ? (
                              <Check
                                aria-hidden="true"
                                className="h-3.5 w-3.5 shrink-0 text-[var(--brand-primary)]"
                              />
                            ) : null}
                          </div>

                          <div className="mt-1.5 flex flex-wrap items-center gap-1.5">
                            <span className="tabular-nums inline-flex items-center rounded-[var(--radius-pill)] bg-[var(--status-fresh-bg)] px-2 py-0.5 text-xs font-medium text-[var(--status-fresh-text)]">
                              {proteinText} · {caloriesText} / 100g
                            </span>

                            <span className="inline-flex items-center rounded-[var(--radius-pill)] bg-[var(--bg-chip-neutral)] px-2 py-0.5 text-xs font-medium text-[var(--text-secondary)]">
                              {STORAGE_STATE_LABELS[item.storageState]}
                            </span>

                            <span className="inline-flex items-center rounded-[var(--radius-pill)] border border-[var(--border-subtle)] bg-[var(--bg-surface)] px-2 py-0.5 text-xs text-[var(--text-secondary)]">
                              {STORAGE_LOCATION_LABELS[item.defaultStorageLocation]}
                            </span>

                            {item.isHighProteinPerishable ? (
                              <span className="inline-flex items-center gap-1 rounded-[var(--radius-pill)] bg-[var(--status-soon-bg)] px-2 py-0.5 text-xs font-medium text-[var(--status-soon-text)]">
                                <Sparkles aria-hidden="true" className="h-3 w-3" />
                                Perishable protein
                              </span>
                            ) : null}

                            {item.dryToCookedFactor > 1 ? (
                              <span className="tabular-nums inline-flex items-center rounded-[var(--radius-pill)] bg-[var(--brand-accent-tint)] px-2 py-0.5 text-xs font-medium text-[var(--brand-accent-text)]">
                                Yield ×{formatMacroValue(item.dryToCookedFactor)}
                              </span>
                            ) : null}
                          </div>
                        </div>
                      </div>
                    </li>
                  );
                })}
              </ul>
              {shouldShowAiEnrich ? (
                <div className="mt-1.5 border-t border-[var(--border-subtle)] pt-1.5">
                  {renderAiEnrichSection()}
                </div>
              ) : null}
            </div>
          )}
        </div>
      ) : null}
    </div>
  );
}
