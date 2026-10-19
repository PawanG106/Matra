import { useEffect, useId, useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Calendar, Loader2, PackagePlus, Scale, X } from 'lucide-react';
import {
  apiClient,
  ApiError,
  type AddInventoryBatchRequest,
  type IngredientCatalogItem,
  type StorageLocation,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import { IngredientAutocomplete } from './IngredientAutocomplete';

export interface AddInventoryBatchModalProps {
  isOpen: boolean;
  onClose: () => void;
  defaultZone?: StorageLocation;
}

const STORAGE_ZONES: { value: StorageLocation; label: string }[] = [
  { value: 'FRIDGE', label: 'Fridge' },
  { value: 'FREEZER', label: 'Freezer' },
  { value: 'PANTRY', label: 'Pantry' },
];

const STORAGE_ZONE_LABELS: Record<StorageLocation, string> = {
  FRIDGE: 'Fridge',
  FREEZER: 'Freezer',
  PANTRY: 'Pantry',
};

function formatLocalDate(date: Date): string {
  const year = date.getFullYear();
  const month = String(date.getMonth() + 1).padStart(2, '0');
  const day = String(date.getDate()).padStart(2, '0');
  return `${year}-${month}-${day}`;
}

function getTodayDateString(): string {
  return formatLocalDate(new Date());
}

function addDaysToDateString(dateStr: string, days: number): string {
  const parts = dateStr.split('-').map(Number);
  if (parts.length !== 3 || parts.some((n) => Number.isNaN(n))) {
    const fallback = new Date();
    fallback.setDate(fallback.getDate() + days);
    return formatLocalDate(fallback);
  }
  const [year, month, day] = parts;
  const date = new Date(year, month - 1, day + days);
  return formatLocalDate(date);
}

export function AddInventoryBatchModal({
  isOpen,
  onClose,
  defaultZone = 'FRIDGE',
}: AddInventoryBatchModalProps) {
  const titleId = useId();
  const gramsInputId = useId();
  const purchaseDateId = useId();
  const expiryDateId = useId();

  const queryClient = useQueryClient();

  const [selectedIngredient, setSelectedIngredient] = useState<IngredientCatalogItem | null>(null);
  const [grams, setGrams] = useState<string>('');
  const [storageLocation, setStorageLocation] = useState<StorageLocation>(defaultZone);
  const [purchaseDate, setPurchaseDate] = useState<string>(getTodayDateString);
  const [expectedExpiryDate, setExpectedExpiryDate] = useState<string>(getTodayDateString);
  const [userEditedExpiry, setUserEditedExpiry] = useState<boolean>(false);
  const [validationError, setValidationError] = useState<string | null>(null);

  const estimatedShelfLifeDays = selectedIngredient
    ? (selectedIngredient.shelfLifeDaysByLocation?.[storageLocation] ??
        selectedIngredient.defaultShelfLifeDays)
    : null;

  // Reset form state whenever the modal opens
  useEffect(() => {
    if (!isOpen) return;
    const today = getTodayDateString();
    setSelectedIngredient(null);
    setGrams('');
    setStorageLocation(defaultZone);
    setPurchaseDate(today);
    setExpectedExpiryDate(today);
    setUserEditedExpiry(false);
    setValidationError(null);
  }, [isOpen, defaultZone]);

  // Auto-compute expected expiry whenever ingredient, zone, or purchase date changes
  useEffect(() => {
    if (!selectedIngredient || userEditedExpiry || !purchaseDate || estimatedShelfLifeDays === null) {
      return;
    }
    setExpectedExpiryDate(addDaysToDateString(purchaseDate, estimatedShelfLifeDays));
  }, [selectedIngredient, storageLocation, purchaseDate, userEditedExpiry, estimatedShelfLifeDays]);

  // Close on Escape (unless an inner control like autocomplete handled it)
  useEffect(() => {
    if (!isOpen) return;

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape' && !event.defaultPrevented) {
        event.preventDefault();
        onClose();
      }
    }

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onClose]);

  const addBatchMutation = useMutation({
    mutationFn: (payload: AddInventoryBatchRequest) => apiClient.inventory.addBatch(payload),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.inventory.all });
      onClose();
    },
  });

  if (!isOpen) {
    return null;
  }

  function handleSelectIngredient(item: IngredientCatalogItem) {
    setSelectedIngredient(item);
    setStorageLocation(item.defaultStorageLocation);
    setUserEditedExpiry(false);
    setValidationError(null);
  }

  function handleStorageLocationChange(nextLocation: StorageLocation) {
    setStorageLocation(nextLocation);
    setUserEditedExpiry(false);
  }

  function handlePurchaseDateChange(nextPurchaseDate: string) {
    setPurchaseDate(nextPurchaseDate);
  }

  function handleExpiryDateChange(nextExpiryDate: string) {
    setExpectedExpiryDate(nextExpiryDate);
    setUserEditedExpiry(true);
  }

  function handleSubmit(event: FormEvent<HTMLFormElement>) {
    event.preventDefault();
    setValidationError(null);

    if (!selectedIngredient) {
      setValidationError('Please search and select an ingredient from the catalog.');
      return;
    }

    const parsedGrams = Number(grams);
    if (!Number.isFinite(parsedGrams) || parsedGrams <= 0) {
      setValidationError('Please enter a valid weight greater than 0 grams.');
      return;
    }

    if (!purchaseDate || !expectedExpiryDate) {
      setValidationError('Please select both purchase and expected expiry dates.');
      return;
    }

    addBatchMutation.mutate({
      ingredientId: selectedIngredient.id,
      grams: Math.round(parsedGrams),
      storageLocation,
      purchaseDate,
      expectedExpiryDate,
    });
  }

  const serverErrorMessage =
    addBatchMutation.error instanceof ApiError
      ? addBatchMutation.error.message
      : addBatchMutation.isError
        ? 'Failed to add inventory batch. Please try again.'
        : null;

  const displayedError = validationError ?? serverErrorMessage;

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-ink-primary/40 p-4 backdrop-blur-[1px]"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget && !addBatchMutation.isPending) {
          onClose();
        }
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        className="w-full max-w-lg rounded-xl border border-border-subtle bg-surface p-card shadow-drawer"
      >
        <div className="flex items-start justify-between gap-3 border-b border-border-subtle pb-3.5">
          <div className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 items-center justify-center rounded-md bg-brand-tint text-brand-primary">
              <PackagePlus className="h-4 w-4" />
            </div>
            <div>
              <h2 id={titleId} className="text-base font-semibold text-ink-primary">
                Add Inventory Batch
              </h2>
              <p className="text-xs text-ink-secondary">
                Log a fresh purchase with automatic shelf-life estimation.
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onClose}
            disabled={addBatchMutation.isPending}
            aria-label="Close modal"
            className="rounded-md p-1.5 text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink-primary disabled:opacity-50"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        <form onSubmit={handleSubmit} className="mt-4 space-y-4">
          <IngredientAutocomplete
            selectedIngredient={selectedIngredient}
            onSelect={handleSelectIngredient}
            disabled={addBatchMutation.isPending}
          />

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label
                htmlFor={gramsInputId}
                className="mb-1.5 block text-sm font-medium text-ink-primary"
              >
                Weight (grams)
              </label>
              <div className="relative">
                <Scale className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-ink-muted" />
                <input
                  id={gramsInputId}
                  type="number"
                  min={1}
                  step="any"
                  inputMode="decimal"
                  value={grams}
                  onChange={(e) => setGrams(e.target.value)}
                  disabled={addBatchMutation.isPending}
                  placeholder="e.g. 250"
                  className="tabular-nums w-full rounded-md border border-border-subtle bg-surface py-2 pl-9 pr-10 text-sm text-ink-primary placeholder:text-ink-muted focus:border-border-focus focus:outline-none focus:ring-2 focus:ring-brand-primary/15 disabled:bg-surface-muted"
                />
                <span className="pointer-events-none absolute right-3 top-1/2 -translate-y-1/2 text-xs font-medium text-ink-muted">
                  g
                </span>
              </div>
            </div>

            <div>
              <span className="mb-1.5 block text-sm font-medium text-ink-primary">
                Storage Zone
              </span>
              <div
                role="radiogroup"
                aria-label="Storage zone"
                className="grid grid-cols-3 gap-1 rounded-md border border-border-subtle bg-surface-muted p-1"
              >
                {STORAGE_ZONES.map((zone) => {
                  const active = storageLocation === zone.value;
                  return (
                    <button
                      key={zone.value}
                      type="button"
                      role="radio"
                      aria-checked={active}
                      disabled={addBatchMutation.isPending}
                      onClick={() => handleStorageLocationChange(zone.value)}
                      className={`rounded-sm px-2 py-1.5 text-xs font-medium transition-colors ${
                        active
                          ? 'bg-surface text-brand-primary shadow-card'
                          : 'text-ink-secondary hover:text-ink-primary'
                      }`}
                    >
                      {zone.label}
                    </button>
                  );
                })}
              </div>
            </div>
          </div>

          <div className="grid grid-cols-1 gap-4 sm:grid-cols-2">
            <div>
              <label
                htmlFor={purchaseDateId}
                className="mb-1.5 flex items-center gap-1.5 text-sm font-medium text-ink-primary"
              >
                <Calendar className="h-3.5 w-3.5 text-ink-muted" />
                <span>Purchase Date</span>
              </label>
              <input
                id={purchaseDateId}
                type="date"
                value={purchaseDate}
                onChange={(e) => handlePurchaseDateChange(e.target.value)}
                disabled={addBatchMutation.isPending}
                className="tabular-nums w-full rounded-md border border-border-subtle bg-surface px-3 py-2 text-sm text-ink-primary focus:border-border-focus focus:outline-none focus:ring-2 focus:ring-brand-primary/15 disabled:bg-surface-muted"
              />
            </div>

            <div>
              <label
                htmlFor={expiryDateId}
                className="mb-1.5 flex items-center gap-1.5 text-sm font-medium text-ink-primary"
              >
                <Calendar className="h-3.5 w-3.5 text-ink-muted" />
                <span>Expected Expiry</span>
              </label>
              <input
                id={expiryDateId}
                type="date"
                value={expectedExpiryDate}
                onChange={(e) => handleExpiryDateChange(e.target.value)}
                disabled={addBatchMutation.isPending}
                className="tabular-nums w-full rounded-md border border-border-subtle bg-surface px-3 py-2 text-sm text-ink-primary focus:border-border-focus focus:outline-none focus:ring-2 focus:ring-brand-primary/15 disabled:bg-surface-muted"
              />
              {selectedIngredient && !userEditedExpiry && estimatedShelfLifeDays !== null && (
                <p className="mt-1.5 text-xs text-[var(--text-muted)]">
                  Auto-estimated:{' '}
                  <span className="tabular-nums font-medium text-[var(--text-secondary)]">
                    {estimatedShelfLifeDays} {estimatedShelfLifeDays === 1 ? 'day' : 'days'}
                  </span>{' '}
                  in {STORAGE_ZONE_LABELS[storageLocation]}
                </p>
              )}
            </div>
          </div>

          {displayedError && (
            <div
              role="alert"
              className="rounded-md border border-status-urgentBorder bg-status-urgentBg px-3 py-2 text-xs font-medium text-status-urgentText"
            >
              {displayedError}
            </div>
          )}

          <div className="flex items-center justify-end gap-2.5 border-t border-border-subtle pt-4">
            <button
              type="button"
              onClick={onClose}
              disabled={addBatchMutation.isPending}
              className="rounded-md border border-border-subtle bg-surface px-3.5 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted hover:text-ink-primary disabled:opacity-50"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={addBatchMutation.isPending}
              className="inline-flex items-center gap-2 rounded-md bg-brand-primary px-4 py-2 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover disabled:opacity-60"
            >
              {addBatchMutation.isPending && <Loader2 className="h-4 w-4 animate-spin" />}
              <span>{addBatchMutation.isPending ? 'Adding...' : 'Add to Inventory'}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
}
