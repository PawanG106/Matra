import { useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Check, Loader2, Plus, Sparkles } from 'lucide-react';
import { ApiError, apiClient, type AddGroceryItemRequest } from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';

const ESSENTIAL_KITCHEN_BASICS = [
  'Salt',
  'Turmeric',
  'Cumin',
  'Oregano',
  'Olive Oil',
  'Ghee',
] as const;

export interface KitchenBasicsCheckBannerProps {
  /** Lowercased item names currently on the active (unpurchased) grocery list. */
  activeItemNames: Set<string>;
}

export function KitchenBasicsCheckBanner({ activeItemNames }: KitchenBasicsCheckBannerProps) {
  const queryClient = useQueryClient();
  const [customItemName, setCustomItemName] = useState('');
  const [customGrams, setCustomGrams] = useState('');
  const [addingKey, setAddingKey] = useState<string | null>(null);
  const [validationError, setValidationError] = useState<string | null>(null);

  const addMutation = useMutation({
    mutationFn: (payload: AddGroceryItemRequest) => apiClient.grocery.add(payload),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.grocery.list });
    },
    onSettled: () => {
      setAddingKey(null);
    },
  });

  const handleQuickAdd = (basicName: string) => {
    const normalized = basicName.trim().toLowerCase();
    if (activeItemNames.has(normalized) || addMutation.isPending) {
      return;
    }

    setValidationError(null);
    setAddingKey(`chip:${normalized}`);
    addMutation.mutate({
      itemName: basicName,
      source: 'MANUAL_BASIC',
    });
  };

  const handleCustomSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    const trimmedName = customItemName.trim();
    if (!trimmedName) {
      setValidationError('Enter an item name to add it to your grocery list.');
      return;
    }

    let parsedGrams: number | undefined;
    if (customGrams.trim() !== '') {
      const numeric = Number(customGrams);
      if (!Number.isFinite(numeric) || numeric <= 0) {
        setValidationError('Grams must be a positive number.');
        return;
      }
      parsedGrams = Math.round(numeric);
    }

    setValidationError(null);
    setAddingKey('custom');
    addMutation.mutate(
      {
        itemName: trimmedName,
        suggestedGrams: parsedGrams ?? null,
        source: 'MANUAL_BASIC',
      },
      {
        onSuccess: () => {
          setCustomItemName('');
          setCustomGrams('');
        },
      },
    );
  };

  const mutationError = addMutation.isError
    ? addMutation.error instanceof ApiError
      ? addMutation.error.message
      : 'Could not add item to grocery list. Please try again.'
    : null;

  const errorMessage = validationError ?? mutationError;

  return (
    <section
      aria-label="Kitchen basics check"
      className="rounded-xl border border-brand-border/40 bg-brand-tint/60 p-card shadow-card"
    >
      <div className="flex flex-col gap-4">
        <div className="flex flex-col gap-1 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-start gap-2.5">
            <div className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-md bg-surface text-brand-primary shadow-card">
              <Sparkles className="h-4 w-4" />
            </div>
            <div>
              <h2 className="text-sm font-semibold text-ink-primary">Kitchen Basics Check</h2>
              <p className="mt-0.5 text-xs text-ink-secondary">
                Untracked cooking essentials aren&apos;t in your gram inventory — tap any running-low
                staple to add it in one click, or add a custom item below.
              </p>
            </div>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-2" role="group" aria-label="Quick-add kitchen basics">
          {ESSENTIAL_KITCHEN_BASICS.map((basic) => {
            const normalized = basic.toLowerCase();
            const isOnList = activeItemNames.has(normalized);
            const isAddingThis = addingKey === `chip:${normalized}` && addMutation.isPending;

            return (
              <button
                key={basic}
                type="button"
                onClick={() => handleQuickAdd(basic)}
                disabled={isOnList || addMutation.isPending}
                aria-pressed={isOnList}
                className={`inline-flex items-center gap-1.5 rounded-pill border px-3 py-1.5 text-xs font-semibold transition-colors ${
                  isOnList
                    ? 'cursor-default border-status-freshBorder bg-status-freshBg text-status-freshText'
                    : 'border-border-strong bg-surface text-ink-primary shadow-card hover:border-brand-border hover:bg-brand-tint hover:text-brand-primary disabled:opacity-60'
                }`}
              >
                {isAddingThis ? (
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                ) : isOnList ? (
                  <Check className="h-3.5 w-3.5" />
                ) : (
                  <Plus className="h-3.5 w-3.5" />
                )}
                <span>{isOnList ? `${basic} · On list` : basic}</span>
              </button>
            );
          })}
        </div>

        <form
          onSubmit={handleCustomSubmit}
          className="flex flex-col gap-2 sm:flex-row sm:items-center"
        >
          <div className="flex-1">
            <label htmlFor="custom-grocery-item" className="sr-only">
              Custom grocery item name
            </label>
            <input
              id="custom-grocery-item"
              type="text"
              value={customItemName}
              onChange={(event) => {
                setCustomItemName(event.target.value);
                if (validationError) setValidationError(null);
              }}
              placeholder="Add custom item (e.g., Black Pepper, Lemon, Coriander)..."
              maxLength={120}
              className="w-full rounded-md border border-border-strong bg-surface px-3 py-2 text-sm text-ink-primary placeholder:text-ink-muted focus:border-border-focus focus:outline-none"
            />
          </div>

          <div className="w-full sm:w-36">
            <label htmlFor="custom-grocery-grams" className="sr-only">
              Target grams (optional)
            </label>
            <input
              id="custom-grocery-grams"
              type="number"
              min={1}
              step={1}
              value={customGrams}
              onChange={(event) => {
                setCustomGrams(event.target.value);
                if (validationError) setValidationError(null);
              }}
              placeholder="Grams (opt)"
              className="tabular-nums w-full rounded-md border border-border-strong bg-surface px-3 py-2 text-sm text-ink-primary placeholder:text-ink-muted focus:border-border-focus focus:outline-none"
            />
          </div>

          <button
            type="submit"
            disabled={addMutation.isPending}
            className="inline-flex items-center justify-center gap-1.5 rounded-md bg-brand-primary px-4 py-2 text-sm font-semibold text-ink-onBrand transition-colors hover:bg-brand-hover disabled:opacity-60"
          >
            {addingKey === 'custom' && addMutation.isPending ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" />
                <span>Adding...</span>
              </>
            ) : (
              <>
                <Plus className="h-4 w-4" />
                <span>Add Item</span>
              </>
            )}
          </button>
        </form>

        {errorMessage && (
          <div
            role="alert"
            className="rounded-lg border border-status-urgentBorder bg-status-urgentBg px-3 py-2 text-xs font-medium text-status-urgentText"
          >
            {errorMessage}
          </div>
        )}
      </div>
    </section>
  );
}
