import { useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import {
  AlertCircle,
  CheckCheck,
  Loader2,
  RotateCcw,
  ShoppingCart,
} from 'lucide-react';
import { ApiError, apiClient, type GroupedGroceryResponse } from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import { CategorizedGroceryList } from './CategorizedGroceryList';
import { KitchenBasicsCheckBanner } from './KitchenBasicsCheckBanner';
import { V2RoadmapCard } from './V2RoadmapCard';

function GrocerySkeleton() {
  return (
    <div className="space-y-4" aria-busy="true" aria-label="Loading smart grocery list">
      <div className="animate-pulse rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div className="h-5 w-48 rounded-md bg-surface-muted" />
        <div className="mt-3 flex flex-wrap gap-2">
          {[1, 2, 3, 4, 5, 6].map((chip) => (
            <div key={chip} className="h-8 w-20 rounded-pill bg-surface-muted" />
          ))}
        </div>
      </div>

      <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
        {[1, 2, 3, 4].map((card) => (
          <div
            key={card}
            className="animate-pulse rounded-xl border border-border-subtle bg-surface p-card shadow-card"
          >
            <div className="flex items-center justify-between border-b border-border-subtle pb-3">
              <div className="h-5 w-44 rounded-md bg-surface-muted" />
              <div className="h-5 w-12 rounded-pill bg-surface-muted" />
            </div>
            <div className="mt-3 space-y-2">
              <div className="h-11 rounded-lg bg-surface-muted" />
              <div className="h-11 rounded-lg bg-surface-muted" />
            </div>
          </div>
        ))}
      </div>
    </div>
  );
}

function flattenGroceryItems(grouped: GroupedGroceryResponse) {
  return [
    ...(grouped.depleted ?? []),
    ...(grouped.discarded ?? []),
    ...(grouped.macroGapSuggestion ?? []),
    ...(grouped.manualBasic ?? []),
  ];
}

export function GroceryPage() {
  const queryClient = useQueryClient();
  const [togglingId, setTogglingId] = useState<string | null>(null);
  const [removingId, setRemovingId] = useState<string | null>(null);
  const [actionError, setActionError] = useState<string | null>(null);

  const groceryQuery = useQuery({
    queryKey: queryKeys.grocery.list,
    queryFn: apiClient.grocery.list,
  });

  const toggleMutation = useMutation({
    mutationFn: (id: string) => apiClient.grocery.toggle(id),
    onMutate: (id) => {
      setActionError(null);
      setTogglingId(id);
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.grocery.list });
    },
    onError: (error) => {
      setActionError(
        error instanceof ApiError
          ? error.message
          : 'Could not update item status. Please try again.',
      );
    },
    onSettled: () => {
      setTogglingId(null);
    },
  });

  const removeMutation = useMutation({
    mutationFn: (id: string) => apiClient.grocery.remove(id),
    onMutate: (id) => {
      setActionError(null);
      setRemovingId(id);
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.grocery.list });
    },
    onError: (error) => {
      setActionError(
        error instanceof ApiError
          ? error.message
          : 'Could not remove item from grocery list. Please try again.',
      );
    },
    onSettled: () => {
      setRemovingId(null);
    },
  });

  const clearPurchasedMutation = useMutation({
    mutationFn: () => apiClient.grocery.clearPurchased(),
    onMutate: () => {
      setActionError(null);
    },
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: queryKeys.grocery.list });
    },
    onError: (error) => {
      setActionError(
        error instanceof ApiError
          ? error.message
          : 'Could not clear purchased items. Please try again.',
      );
    },
  });

  const { totalCount, remainingCount, purchasedCount, activeItemNames } = useMemo(() => {
    if (!groceryQuery.data) {
      return {
        totalCount: 0,
        remainingCount: 0,
        purchasedCount: 0,
        activeItemNames: new Set<string>(),
      };
    }

    const allItems = flattenGroceryItems(groceryQuery.data);
    const active = allItems.filter((item) => !item.isPurchased);
    const names = new Set(active.map((item) => item.itemName.trim().toLowerCase()));

    return {
      totalCount: allItems.length,
      remainingCount: active.length,
      purchasedCount: allItems.length - active.length,
      activeItemNames: names,
    };
  }, [groceryQuery.data]);

  const loadErrorMessage = groceryQuery.isError
    ? groceryQuery.error instanceof ApiError
      ? groceryQuery.error.message
      : 'Unable to load your smart grocery list.'
    : null;

  return (
    <div className="space-y-4">
      <header className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div className="flex flex-col gap-4 sm:flex-row sm:items-center sm:justify-between">
          <div className="flex items-start gap-3">
            <div className="flex h-10 w-10 shrink-0 items-center justify-center rounded-lg bg-brand-tint text-brand-primary">
              <ShoppingCart className="h-5 w-5" />
            </div>
            <div>
              <div className="flex flex-wrap items-center gap-2.5">
                <h1 className="text-xl font-semibold text-ink-primary">Smart Grocery List</h1>
                {!groceryQuery.isLoading && !groceryQuery.isError && (
                  <span className="tabular-nums rounded-pill border border-border-subtle bg-surface-muted px-2.5 py-0.5 text-xs font-semibold text-ink-secondary">
                    {remainingCount} remaining · {totalCount} total
                  </span>
                )}
              </div>
              <p className="mt-0.5 text-sm text-ink-secondary">
                Restock depleted ingredients, spoiled items, protein gap staples, and kitchen
                basics.
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={() => clearPurchasedMutation.mutate()}
            disabled={purchasedCount === 0 || clearPurchasedMutation.isPending}
            className="inline-flex shrink-0 items-center justify-center gap-2 rounded-md border border-border-strong bg-surface px-3.5 py-2 text-xs font-semibold text-ink-primary transition-colors hover:bg-surface-muted disabled:cursor-not-allowed disabled:opacity-50"
          >
            {clearPurchasedMutation.isPending ? (
              <>
                <Loader2 className="h-3.5 w-3.5 animate-spin" />
                <span>Clearing...</span>
              </>
            ) : (
              <>
                <CheckCheck className="h-3.5 w-3.5" />
                <span className="tabular-nums">
                  Clear Purchased{purchasedCount > 0 ? ` (${purchasedCount})` : ''}
                </span>
              </>
            )}
          </button>
        </div>
      </header>

      <KitchenBasicsCheckBanner activeItemNames={activeItemNames} />

      {actionError && (
        <div
          role="alert"
          className="flex items-center gap-2 rounded-xl border border-status-urgentBorder bg-status-urgentBg px-4 py-3 text-xs font-medium text-status-urgentText"
        >
          <AlertCircle className="h-4 w-4 shrink-0" />
          <span>{actionError}</span>
        </div>
      )}

      {groceryQuery.isLoading ? (
        <GrocerySkeleton />
      ) : groceryQuery.isError ? (
        <section
          role="alert"
          className="rounded-xl border border-status-urgentBorder bg-status-urgentBg p-card shadow-card"
        >
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-start gap-2.5">
              <AlertCircle className="mt-0.5 h-5 w-5 shrink-0 text-status-urgentText" />
              <div>
                <h2 className="text-sm font-semibold text-status-urgentText">
                  Failed to load grocery list
                </h2>
                <p className="mt-0.5 text-xs text-status-urgentText/90">{loadErrorMessage}</p>
              </div>
            </div>
            <button
              type="button"
              onClick={() => groceryQuery.refetch()}
              className="inline-flex items-center justify-center gap-1.5 rounded-md border border-status-urgentBorder bg-surface px-3 py-1.5 text-xs font-semibold text-status-urgentText transition-colors hover:bg-surface-muted"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              <span>Retry</span>
            </button>
          </div>
        </section>
      ) : totalCount === 0 ? (
        <section className="rounded-xl border border-border-subtle bg-surface p-8 text-center shadow-card">
          <div className="mx-auto flex h-11 w-11 items-center justify-center rounded-full bg-brand-tint text-brand-primary">
            <ShoppingCart className="h-5 w-5" />
          </div>
          <h2 className="mt-3 text-base font-semibold text-ink-primary">
            Your grocery list is empty
          </h2>
          <p className="mx-auto mt-1 max-w-md text-xs text-ink-muted">
            Depleted or discarded kitchen batches and protein shortfall suggestions will appear here
            automatically. You can also tap any kitchen basic above to add it right away.
          </p>
        </section>
      ) : (
        <CategorizedGroceryList
          grouped={groceryQuery.data!}
          togglingId={togglingId}
          removingId={removingId}
          onToggle={(id) => toggleMutation.mutate(id)}
          onRemove={(id) => removeMutation.mutate(id)}
        />
      )}

      <V2RoadmapCard platforms={groceryQuery.data?.v2Platforms} />
    </div>
  );
}
