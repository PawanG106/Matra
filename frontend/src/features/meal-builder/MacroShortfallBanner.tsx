import { useState } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { AlertTriangle, CheckCircle2, Loader2, ShoppingCart } from 'lucide-react';
import {
  ApiError,
  apiClient,
  type AddGroceryItemRequest,
  type ProteinStapleSuggestion,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';

export interface MacroShortfallBannerProps {
  shortfallProteinG: number;
  shortfallCalories?: number;
  recommendedProteinStaples?: ProteinStapleSuggestion[];
}

function formatGrams(grams: number): string {
  if (Number.isInteger(grams)) {
    return `${grams}g`;
  }
  return `${Number(grams.toFixed(1))}g`;
}

export function MacroShortfallBanner({
  shortfallProteinG,
  shortfallCalories = 0,
  recommendedProteinStaples = [],
}: MacroShortfallBannerProps) {
  const queryClient = useQueryClient();
  const [hasAdded, setHasAdded] = useState(false);

  const addStaplesMutation = useMutation({
    mutationFn: (items: AddGroceryItemRequest[]) => apiClient.grocery.addBatch(items),
    onSuccess: async () => {
      setHasAdded(true);
      await queryClient.invalidateQueries({ queryKey: queryKeys.grocery.list });
    },
  });

  const handleAddStaples = () => {
    if (hasAdded || addStaplesMutation.isPending || recommendedProteinStaples.length === 0) {
      return;
    }

    const items: AddGroceryItemRequest[] = recommendedProteinStaples.map((staple) => ({
      ingredientId: staple.ingredientId,
      itemName: staple.canonicalName,
      suggestedGrams: staple.suggestedGrams,
      source: 'MACRO_GAP_SUGGESTION',
      dietaryTag: staple.dietaryTag,
    }));

    addStaplesMutation.mutate(items);
  };

  const errorMessage = addStaplesMutation.isError
    ? addStaplesMutation.error instanceof ApiError
      ? addStaplesMutation.error.message
      : 'Could not add protein staples to your grocery list. Please try again.'
    : null;

  return (
    <section
      aria-label="Macro shortfall alert"
      className="rounded-xl border border-status-soonAccent/40 bg-status-soonBg p-card shadow-card"
    >
      <div className="flex flex-col gap-4 lg:flex-row lg:items-start lg:justify-between">
        <div className="space-y-2">
          <div className="flex items-start gap-2.5">
            <div className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-md bg-surface/80 text-status-soonText">
              <AlertTriangle className="h-4 w-4" />
            </div>
            <div>
              <h2 className="tabular-nums text-sm font-semibold text-status-soonText">
                Short by {Math.round(shortfallProteinG)}g protein with current stock
              </h2>
              {shortfallCalories > 0 && (
                <p className="tabular-nums mt-0.5 text-xs text-status-soonText/90">
                  Also short by {Math.round(shortfallCalories).toLocaleString()} kcal against your
                  remaining daily target.
                </p>
              )}
            </div>
          </div>

          {recommendedProteinStaples.length > 0 && (
            <div className="pt-1">
              <div className="text-[11px] font-semibold uppercase tracking-wide text-status-soonText/80">
                Recommended Dietary-Matched Protein Staples
              </div>
              <ul className="mt-2 grid grid-cols-1 gap-2 sm:grid-cols-2 lg:grid-cols-3">
                {recommendedProteinStaples.map((staple) => (
                  <li
                    key={staple.ingredientId}
                    className="flex items-center justify-between gap-3 rounded-lg border border-border-subtle bg-surface px-3 py-2 text-xs shadow-card"
                  >
                    <div className="min-w-0">
                      <div className="truncate font-semibold text-ink-primary">
                        {staple.canonicalName}
                      </div>
                      <div className="tabular-nums text-[11px] text-ink-muted">
                        {Math.round(staple.proteinPer100g)}g protein / 100g
                      </div>
                    </div>
                    <span className="tabular-nums shrink-0 rounded-pill border border-status-freshBorder bg-status-freshBg px-2 py-0.5 text-[11px] font-semibold text-status-freshText">
                      {formatGrams(staple.suggestedGrams)}
                    </span>
                  </li>
                ))}
              </ul>
            </div>
          )}
        </div>

        {recommendedProteinStaples.length > 0 && (
          <div className="flex shrink-0 flex-col items-stretch gap-2 lg:items-end">
            <button
              type="button"
              onClick={handleAddStaples}
              disabled={hasAdded || addStaplesMutation.isPending}
              className={`inline-flex items-center justify-center gap-2 rounded-md px-4 py-2.5 text-xs font-semibold transition-colors ${
                hasAdded
                  ? 'border border-status-freshBorder bg-status-freshBg text-status-freshText cursor-default'
                  : 'bg-brand-primary text-ink-onBrand hover:bg-brand-hover disabled:opacity-60'
              }`}
            >
              {addStaplesMutation.isPending ? (
                <>
                  <Loader2 className="h-3.5 w-3.5 animate-spin" />
                  <span>Adding to Grocery List...</span>
                </>
              ) : hasAdded ? (
                <>
                  <CheckCircle2 className="h-3.5 w-3.5" />
                  <span>Added to Grocery List</span>
                </>
              ) : (
                <>
                  <ShoppingCart className="h-3.5 w-3.5" />
                  <span>+ Add Protein Staples to Grocery List</span>
                </>
              )}
            </button>
          </div>
        )}
      </div>

      {hasAdded && (
        <div
          role="status"
          className="mt-3 flex items-center gap-2 rounded-lg border border-status-freshBorder bg-status-freshBg px-3 py-2 text-xs font-medium text-status-freshText"
        >
          <CheckCircle2 className="h-4 w-4 shrink-0" />
          <span className="tabular-nums">
            Added {recommendedProteinStaples.length} protein staple
            {recommendedProteinStaples.length === 1 ? '' : 's'} to your Grocery List.
          </span>
        </div>
      )}

      {errorMessage && (
        <div
          role="alert"
          className="mt-3 rounded-lg border border-status-urgentBorder bg-status-urgentBg px-3 py-2 text-xs font-medium text-status-urgentText"
        >
          {errorMessage}
        </div>
      )}
    </section>
  );
}
