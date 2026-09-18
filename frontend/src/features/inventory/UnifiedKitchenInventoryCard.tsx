import { useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  Archive,
  Check,
  ChevronDown,
  ChevronRight,
  Loader2,
  Package,
  Pencil,
  Plus,
  Refrigerator,
  Snowflake,
  Trash2,
  X,
} from 'lucide-react';
import {
  apiClient,
  ApiError,
  type InventoryBatchDto,
  type InventoryItemGroupDto,
  type StorageLocation,
  type StorageState,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import { AddInventoryBatchModal } from './AddInventoryBatchModal';

const STORAGE_TABS: {
  key: StorageLocation;
  label: string;
  icon: typeof Refrigerator;
  emptyHint: string;
}[] = [
  {
    key: 'FRIDGE',
    label: 'Fridge',
    icon: Refrigerator,
    emptyHint: 'Keep fresh dairy, meats, and produce tracked here with expiry alerts.',
  },
  {
    key: 'FREEZER',
    label: 'Freezer',
    icon: Snowflake,
    emptyHint: 'Track frozen proteins and batch-prepped ingredients for longer shelf life.',
  },
  {
    key: 'PANTRY',
    label: 'Pantry',
    icon: Archive,
    emptyHint: 'Store dry grains, lentils, oils, and shelf-stable staples here.',
  },
];

const STORAGE_STATE_LABELS: Record<StorageState, string> = {
  RAW: 'Raw',
  DRY: 'Dry',
  COOKED: 'Cooked',
};

function formatExpiryCountdown(daysUntilExpiry: number): string {
  if (daysUntilExpiry < 0) {
    const overdue = Math.abs(daysUntilExpiry);
    return overdue === 1 ? 'Expired 1d ago' : `Expired ${overdue}d ago`;
  }
  if (daysUntilExpiry === 0) {
    return 'Exp today';
  }
  if (daysUntilExpiry === 1) {
    return 'Exp tomorrow';
  }
  return `Exp in ${daysUntilExpiry}d`;
}

function getExpiryPillClasses(daysUntilExpiry: number): string {
  if (daysUntilExpiry <= 2) {
    return 'border border-status-urgentBorder bg-status-urgentBg text-status-urgentText';
  }
  if (daysUntilExpiry <= 5) {
    return 'border border-transparent bg-status-soonBg text-status-soonText';
  }
  return 'border border-status-freshBorder bg-status-freshBg text-status-freshText';
}

interface BatchRowProps {
  batch: InventoryBatchDto;
  index: number;
  isNextToUse: boolean;
}

type BatchRowMode = 'idle' | 'editing' | 'confirmDiscard';

function BatchRow({ batch, index, isNextToUse }: BatchRowProps) {
  const queryClient = useQueryClient();
  const [mode, setMode] = useState<BatchRowMode>('idle');
  const [gramsInput, setGramsInput] = useState<string>(String(batch.remainingGrams));
  const [errorMessage, setErrorMessage] = useState<string | null>(null);

  const invalidateInventoryAndGrocery = async () => {
    await Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.inventory.all }),
      queryClient.invalidateQueries({ queryKey: queryKeys.grocery.list }),
    ]);
  };

  const updateGramsMutation = useMutation({
    mutationFn: (remainingGrams: number) =>
      apiClient.inventory.updateBatchGrams(batch.batchId, remainingGrams),
    onSuccess: async () => {
      setErrorMessage(null);
      setMode('idle');
      await invalidateInventoryAndGrocery();
    },
    onError: (err) => {
      setErrorMessage(
        err instanceof ApiError ? err.message : 'Failed to update grams. Please try again.',
      );
    },
  });

  const discardMutation = useMutation({
    mutationFn: () => apiClient.inventory.discardBatch(batch.batchId),
    onSuccess: async () => {
      setErrorMessage(null);
      setMode('idle');
      await invalidateInventoryAndGrocery();
    },
    onError: (err) => {
      setErrorMessage(
        err instanceof ApiError ? err.message : 'Failed to discard batch. Please try again.',
      );
    },
  });

  const isPending = updateGramsMutation.isPending || discardMutation.isPending;

  const openEditor = () => {
    setErrorMessage(null);
    updateGramsMutation.reset();
    discardMutation.reset();
    setGramsInput(String(batch.remainingGrams));
    setMode('editing');
  };

  const openDiscardConfirm = () => {
    setErrorMessage(null);
    updateGramsMutation.reset();
    discardMutation.reset();
    setMode('confirmDiscard');
  };

  const handleCancel = () => {
    if (isPending) return;
    setErrorMessage(null);
    setGramsInput(String(batch.remainingGrams));
    setMode('idle');
  };

  const handleSaveGrams = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    if (isPending) return;

    const parsed = Number(gramsInput);
    if (!gramsInput.trim() || !Number.isFinite(parsed) || parsed < 0) {
      setErrorMessage('Enter a valid non-negative gram amount.');
      return;
    }

    setErrorMessage(null);
    updateGramsMutation.mutate(parsed);
  };

  return (
    <li className="rounded-md bg-surface px-3 py-2 text-xs text-ink-secondary">
      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap items-center gap-1.5">
          <span className="tabular-nums font-medium text-ink-primary">Batch {index + 1}</span>
          <span className="text-ink-muted">•</span>
          <span className="tabular-nums font-semibold text-ink-primary">
            {batch.remainingGrams.toLocaleString()}g
          </span>
          <span className="text-ink-muted">•</span>
          <span className="tabular-nums">{formatExpiryCountdown(batch.daysUntilExpiry)}</span>
          {isNextToUse && (
            <span className="ml-1 rounded-pill border border-brand-border/40 bg-brand-tint px-2 py-0.5 text-[11px] font-semibold text-brand-primary">
              Next to use
            </span>
          )}
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          <span className="tabular-nums mr-1 text-[11px] text-ink-muted">
            Exp {batch.expectedExpiryDate}
          </span>

          {mode === 'idle' && (
            <>
              <button
                type="button"
                disabled={isPending}
                onClick={openEditor}
                className="inline-flex items-center gap-1 rounded-sm border border-border-subtle bg-surface-muted px-2 py-1 text-[11px] font-medium text-ink-primary transition-colors hover:border-border-strong hover:bg-surface-subtle disabled:cursor-not-allowed disabled:opacity-50"
              >
                <Pencil className="h-3 w-3" />
                <span>Quick Edit Grams</span>
              </button>

              <button
                type="button"
                disabled={isPending}
                onClick={openDiscardConfirm}
                className="inline-flex items-center gap-1 rounded-sm border border-status-urgentBorder bg-status-urgentBg px-2 py-1 text-[11px] font-medium text-status-urgentText transition-colors hover:bg-status-urgentBadge disabled:cursor-not-allowed disabled:opacity-50"
              >
                <Trash2 className="h-3 w-3" />
                <span>Spoiled / Discard</span>
              </button>
            </>
          )}
        </div>
      </div>

      {mode === 'editing' && (
        <form
          onSubmit={handleSaveGrams}
          className="mt-2 flex flex-wrap items-center gap-1.5 border-t border-border-subtle pt-2"
        >
          <label htmlFor={`batch-grams-${batch.batchId}`} className="sr-only">
            Remaining grams for Batch {index + 1}
          </label>
          <input
            id={`batch-grams-${batch.batchId}`}
            type="number"
            min="0"
            step="1"
            disabled={isPending}
            value={gramsInput}
            onChange={(e) => setGramsInput(e.target.value)}
            className="tabular-nums w-24 rounded-sm border border-border-strong bg-surface px-2 py-1 text-xs font-medium text-ink-primary focus:border-border-focus focus:outline-none disabled:opacity-50"
          />
          <span className="text-[11px] text-ink-muted">g</span>
          <button
            type="submit"
            disabled={isPending}
            className="inline-flex items-center gap-1 rounded-sm bg-brand-primary px-2.5 py-1 text-[11px] font-medium text-ink-onBrand transition-colors hover:bg-brand-hover disabled:cursor-not-allowed disabled:opacity-50"
          >
            {updateGramsMutation.isPending ? (
              <Loader2 className="h-3 w-3 animate-spin" />
            ) : (
              <Check className="h-3 w-3" />
            )}
            <span>Save</span>
          </button>
          <button
            type="button"
            disabled={isPending}
            onClick={handleCancel}
            className="inline-flex items-center gap-1 rounded-sm border border-border-subtle bg-surface-muted px-2 py-1 text-[11px] font-medium text-ink-secondary transition-colors hover:bg-surface-subtle disabled:cursor-not-allowed disabled:opacity-50"
          >
            <X className="h-3 w-3" />
            <span>Cancel</span>
          </button>
        </form>
      )}

      {mode === 'confirmDiscard' && (
        <div className="mt-2 flex flex-wrap items-center justify-between gap-2 border-t border-border-subtle pt-2">
          <span className="text-[11px] font-semibold text-status-urgentText">Discard?</span>
          <div className="flex items-center gap-1.5">
            <button
              type="button"
              disabled={isPending}
              onClick={() => discardMutation.mutate()}
              className="inline-flex items-center gap-1 rounded-sm bg-status-urgentText px-2.5 py-1 text-[11px] font-medium text-ink-onBrand transition-opacity hover:opacity-90 disabled:cursor-not-allowed disabled:opacity-50"
            >
              {discardMutation.isPending ? (
                <Loader2 className="h-3 w-3 animate-spin" />
              ) : (
                <Trash2 className="h-3 w-3" />
              )}
              <span>Confirm</span>
            </button>
            <button
              type="button"
              disabled={isPending}
              onClick={handleCancel}
              className="inline-flex items-center gap-1 rounded-sm border border-border-subtle bg-surface-muted px-2 py-1 text-[11px] font-medium text-ink-secondary transition-colors hover:bg-surface-subtle disabled:cursor-not-allowed disabled:opacity-50"
            >
              <X className="h-3 w-3" />
              <span>Cancel</span>
            </button>
          </div>
        </div>
      )}

      {errorMessage && (
        <p role="alert" className="mt-1.5 text-[11px] font-medium text-status-urgentText">
          {errorMessage}
        </p>
      )}
    </li>
  );
}

interface InventoryItemRowProps {
  item: InventoryItemGroupDto;
}

function InventoryItemRow({ item }: InventoryItemRowProps) {
  const [isExpanded, setIsExpanded] = useState(false);

  const sortedBatches = [...item.batches].sort(
    (a, b) => a.fifoPriorityOrder - b.fifoPriorityOrder,
  );

  return (
    <div className="rounded-lg border border-border-subtle bg-surface transition-colors hover:border-border-strong">
      <button
        type="button"
        onClick={() => setIsExpanded((prev) => !prev)}
        aria-expanded={isExpanded}
        className="flex w-full items-center justify-between gap-3 px-3.5 py-3 text-left"
      >
        <div className="flex min-w-0 items-center gap-2.5">
          <span className="text-ink-muted">
            {isExpanded ? (
              <ChevronDown className="h-4 w-4 shrink-0" />
            ) : (
              <ChevronRight className="h-4 w-4 shrink-0" />
            )}
          </span>

          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <span className="tabular-nums text-sm font-semibold text-ink-primary">
                {item.totalRemainingGrams.toLocaleString()}g {item.canonicalName}
              </span>
              <span className="rounded-pill bg-surface-chip px-2 py-0.5 text-[11px] font-medium text-ink-secondary">
                {STORAGE_STATE_LABELS[item.storageState]}
              </span>
              {sortedBatches.length > 1 && (
                <span className="tabular-nums text-[11px] text-ink-muted">
                  {sortedBatches.length} batches
                </span>
              )}
            </div>
          </div>
        </div>

        <span
          className={`tabular-nums shrink-0 rounded-pill px-2.5 py-0.5 text-xs font-medium ${getExpiryPillClasses(
            item.earliestDaysUntilExpiry,
          )}`}
        >
          {formatExpiryCountdown(item.earliestDaysUntilExpiry)}
        </span>
      </button>

      {isExpanded && (
        <div className="border-t border-border-subtle bg-surface-muted/60 px-3.5 py-2.5">
          <ul className="space-y-1.5">
            {sortedBatches.map((batch: InventoryBatchDto, index: number) => {
              const isNextToUse = batch.fifoPriorityOrder === 1 || index === 0;
              return (
                <BatchRow
                  key={batch.batchId}
                  batch={batch}
                  index={index}
                  isNextToUse={isNextToUse}
                />
              );
            })}
          </ul>
        </div>
      )}
    </div>
  );
}

export function UnifiedKitchenInventoryCard() {
  const [activeZone, setActiveZone] = useState<StorageLocation>('FRIDGE');
  const [isAddModalOpen, setIsAddModalOpen] = useState(false);

  const inventoryQuery = useQuery({
    queryKey: queryKeys.inventory.all,
    queryFn: apiClient.inventory.getAll,
  });

  if (inventoryQuery.isLoading) {
    return (
      <section className="flex h-full flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div className="space-y-4">
          <div className="flex items-center justify-between">
            <div className="h-5 w-40 animate-pulse rounded-sm bg-surface-subtle" />
            <div className="h-8 w-24 animate-pulse rounded-md bg-surface-subtle" />
          </div>
          <div className="h-9 w-full animate-pulse rounded-md bg-surface-subtle" />
          <div className="space-y-2.5">
            <div className="h-12 w-full animate-pulse rounded-lg bg-surface-subtle" />
            <div className="h-12 w-full animate-pulse rounded-lg bg-surface-subtle" />
            <div className="h-12 w-full animate-pulse rounded-lg bg-surface-subtle" />
          </div>
        </div>
      </section>
    );
  }

  if (inventoryQuery.isError || !inventoryQuery.data) {
    return (
      <section className="flex h-full flex-col justify-between rounded-xl border border-status-urgentBorder bg-status-urgentBg p-card shadow-card">
        <div>
          <h2 className="text-base font-semibold text-status-urgentText">Kitchen Inventory</h2>
          <p className="mt-2 text-sm text-status-urgentText">
            Unable to load your kitchen inventory right now. Please refresh or try again.
          </p>
        </div>
      </section>
    );
  }

  const { zones, counts } = inventoryQuery.data;
  const activeItems = zones[activeZone] ?? [];
  const activeTabMeta = STORAGE_TABS.find((t) => t.key === activeZone) ?? STORAGE_TABS[0];
  const ActiveZoneIcon = activeTabMeta.icon;

  return (
    <>
      <section className="flex h-full flex-col rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        {/* Header */}
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Refrigerator className="h-4 w-4 text-brand-primary" />
            <h2 className="text-base font-semibold text-ink-primary">Kitchen Inventory</h2>
          </div>

          <button
            type="button"
            onClick={() => setIsAddModalOpen(true)}
            className="inline-flex items-center gap-1.5 rounded-md bg-brand-primary px-3 py-1.5 text-xs font-medium text-ink-onBrand transition-colors hover:bg-brand-hover"
          >
            <Plus className="h-3.5 w-3.5" />
            <span>Add Item</span>
          </button>
        </div>

        {/* Segmented Storage Tabs */}
        <div
          role="tablist"
          aria-label="Kitchen storage zones"
          className="mt-4 grid grid-cols-3 gap-1 rounded-lg border border-border-subtle bg-surface-muted p-1"
        >
          {STORAGE_TABS.map((tab) => {
            const isSelected = activeZone === tab.key;
            const count = counts[tab.key] ?? 0;
            const TabIcon = tab.icon;

            return (
              <button
                key={tab.key}
                type="button"
                role="tab"
                aria-selected={isSelected}
                onClick={() => setActiveZone(tab.key)}
                className={`inline-flex items-center justify-center gap-1.5 rounded-md px-2.5 py-1.5 text-xs font-medium transition-colors ${
                  isSelected
                    ? 'bg-surface text-brand-primary shadow-card'
                    : 'text-ink-secondary hover:text-ink-primary'
                }`}
              >
                <TabIcon className="h-3.5 w-3.5 shrink-0" />
                <span>{tab.label}</span>
                <span
                  className={`tabular-nums rounded-pill px-1.5 py-0.5 text-[11px] ${
                    isSelected
                      ? 'bg-brand-tint text-brand-primary'
                      : 'bg-surface-chip text-ink-muted'
                  }`}
                >
                  {count}
                </span>
              </button>
            );
          })}
        </div>

        {/* Zone Contents */}
        <div role="tabpanel" aria-label={`${activeTabMeta.label} inventory`} className="mt-4 flex-1">
          {activeItems.length === 0 ? (
            <div className="flex flex-col items-center justify-center rounded-lg border border-dashed border-border-strong bg-surface-muted/60 px-4 py-8 text-center">
              <div className="flex h-10 w-10 items-center justify-center rounded-full bg-brand-tint text-brand-primary">
                <ActiveZoneIcon className="h-5 w-5" />
              </div>
              <h3 className="mt-3 text-sm font-semibold text-ink-primary">
                Your {activeTabMeta.label} is empty
              </h3>
              <p className="mt-1 max-w-xs text-xs text-ink-secondary">{activeTabMeta.emptyHint}</p>
              <button
                type="button"
                onClick={() => setIsAddModalOpen(true)}
                className="mt-4 inline-flex items-center gap-1.5 rounded-md border border-brand-border/40 bg-brand-tint px-3.5 py-2 text-xs font-semibold text-brand-primary transition-colors hover:bg-brand-tintHover"
              >
                <Package className="h-3.5 w-3.5" />
                <span>+ Add First Ingredient</span>
              </button>
            </div>
          ) : (
            <div className="space-y-2">
              {activeItems.map((item) => (
                <InventoryItemRow key={`${item.storageLocation}-${item.ingredientId}`} item={item} />
              ))}
            </div>
          )}
        </div>
      </section>

      <AddInventoryBatchModal
        isOpen={isAddModalOpen}
        onClose={() => setIsAddModalOpen(false)}
        defaultZone={activeZone}
      />
    </>
  );
}
