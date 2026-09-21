import { useState } from 'react';
import {
  AlertCircle,
  AlertTriangle,
  CalendarClock,
  ChevronDown,
  ChevronUp,
  Flame,
  History,
  Loader2,
  RotateCcw,
  Scale,
  Sparkles,
  UtensilsCrossed,
} from 'lucide-react';
import { useMutation, useQuery } from '@tanstack/react-query';
import { Link, useNavigate } from 'react-router-dom';
import {
  ApiError,
  apiClient,
  type MealHistoryItemDto,
  type MealLogItemDto,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import { formatGrams, formatMacroValue } from '../meal-builder/meal-formatters';
import { formatMealSlotLabel, saveMealSession } from '../meal-builder/meal-session';

function formatCookedTimestamp(isoTimestamp: string): string {
  const date = new Date(isoTimestamp);
  if (Number.isNaN(date.getTime())) {
    return isoTimestamp;
  }
  return date.toLocaleString(undefined, {
    month: 'short',
    day: 'numeric',
    year: 'numeric',
    hour: 'numeric',
    minute: '2-digit',
  });
}

function formatWeighingModeLabel(weighingMode: string): string {
  const normalized = weighingMode.trim().toUpperCase();
  switch (normalized) {
    case 'RAW':
    case 'DRY':
    case 'WEIGH_RAW_DRY':
      return 'Raw / Dry';
    case 'COOKED':
    case 'SOAKED':
    case 'BOILED':
    case 'AFTER_SOAK_OR_BOIL':
    case 'WEIGH_AFTER_SOAK_OR_BOIL':
    case 'WEIGH_AFTER_SOAK_BOIL':
      return 'After Soak / Boil';
    default:
      return weighingMode
        .replace(/_/g, ' ')
        .toLowerCase()
        .replace(/\b\w/g, (char) => char.toUpperCase());
  }
}

function HistorySkeleton() {
  return (
    <div className="space-y-4" aria-busy="true" aria-label="Loading meal history">
      {[1, 2, 3].map((item) => (
        <div
          key={item}
          className="animate-pulse rounded-xl border border-border-subtle bg-surface p-card shadow-card"
        >
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="space-y-2">
              <div className="h-5 w-24 rounded-pill bg-surface-muted" />
              <div className="h-6 w-64 rounded-md bg-surface-muted" />
              <div className="h-4 w-40 rounded-md bg-surface-muted" />
            </div>
            <div className="h-9 w-32 rounded-md bg-surface-muted" />
          </div>
          <div className="mt-4 grid grid-cols-2 gap-2 sm:grid-cols-4">
            {[1, 2, 3, 4].map((pill) => (
              <div key={pill} className="h-12 rounded-lg bg-surface-muted" />
            ))}
          </div>
        </div>
      ))}
    </div>
  );
}

export function MealHistoryPage() {
  const navigate = useNavigate();
  const [preparingMealId, setPreparingMealId] = useState<string | null>(null);
  const [prepareError, setPrepareError] = useState<string | null>(null);

  const historyQuery = useQuery({
    queryKey: queryKeys.meals.history,
    queryFn: apiClient.meals.getHistory,
  });

  const prepareMutation = useMutation({
    mutationFn: (mealLogId: string) => apiClient.meals.prepareCookAgain(mealLogId),
    onMutate: (mealLogId) => {
      setPrepareError(null);
      setPreparingMealId(mealLogId);
    },
    onSuccess: (session) => {
      saveMealSession(session);
      navigate('/meals/options', { state: { mealSession: session } });
    },
    onError: (error) => {
      const message =
        error instanceof ApiError
          ? error.message || 'Unable to prepare this meal right now. Please check your inventory.'
          : 'Unable to prepare this meal right now. Please try again.';
      setPrepareError(message);
    },
    onSettled: () => {
      setPreparingMealId(null);
    },
  });

  function handleCookAgain(item: MealHistoryItemDto) {
    if (!item.canCookAgain || prepareMutation.isPending) {
      return;
    }
    prepareMutation.mutate(item.id);
  }

  return (
    <div className="space-y-4">
      {/* Page Header */}
      <section className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
          <div>
            <div className="flex items-center gap-2">
              <History className="h-5 w-5 text-brand-primary" />
              <h1 className="text-xl font-semibold text-ink-primary">Meal History</h1>
            </div>
            <p className="mt-1 text-sm text-ink-secondary">
              Review your confirmed meals, exact kitchen-scale weights, and re-cook favorites when
              your pantry has the stock.
            </p>
          </div>

          {historyQuery.data && historyQuery.data.length > 0 && (
            <div className="tabular-nums rounded-pill border border-border-subtle bg-surface-muted px-3 py-1 text-xs font-medium text-ink-secondary">
              {historyQuery.data.length}{' '}
              {historyQuery.data.length === 1 ? 'meal logged' : 'meals logged'}
            </div>
          )}
        </div>
      </section>

      {/* Prepare Cook Again Error */}
      {prepareError && (
        <div
          role="alert"
          className="flex items-start gap-2.5 rounded-lg border border-status-urgentBorder bg-status-urgentBg px-4 py-3 text-sm text-status-urgentText"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
          <div className="flex-1">{prepareError}</div>
        </div>
      )}

      {/* Loading State */}
      {historyQuery.isLoading && <HistorySkeleton />}

      {/* Error State */}
      {historyQuery.isError && !historyQuery.isLoading && (
        <section
          role="alert"
          className="rounded-xl border border-status-urgentBorder bg-status-urgentBg p-card text-status-urgentText shadow-card"
        >
          <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
            <div className="flex items-start gap-2.5">
              <AlertCircle className="mt-0.5 h-5 w-5 shrink-0" />
              <div>
                <h2 className="text-sm font-semibold">Unable to load meal history</h2>
                <p className="mt-0.5 text-xs opacity-90">
                  {historyQuery.error instanceof ApiError
                    ? historyQuery.error.message
                    : 'Please check your connection and try again.'}
                </p>
              </div>
            </div>
            <button
              type="button"
              onClick={() => void historyQuery.refetch()}
              className="inline-flex shrink-0 items-center justify-center gap-1.5 rounded-md border border-status-urgentBorder bg-surface px-3 py-1.5 text-xs font-semibold text-status-urgentText transition-colors hover:bg-surface-muted"
            >
              <RotateCcw className="h-3.5 w-3.5" />
              <span>Retry</span>
            </button>
          </div>
        </section>
      )}

      {/* Empty State */}
      {!historyQuery.isLoading &&
        !historyQuery.isError &&
        historyQuery.data &&
        historyQuery.data.length === 0 && (
          <section className="mx-auto max-w-xl rounded-xl border border-border-subtle bg-surface p-card text-center shadow-card">
            <div className="mx-auto flex h-12 w-12 items-center justify-center rounded-full bg-surface-muted text-brand-primary">
              <UtensilsCrossed className="h-6 w-6" />
            </div>
            <h2 className="mt-4 text-lg font-semibold text-ink-primary">No Meals Logged Yet</h2>
            <p className="mt-1.5 text-sm text-ink-secondary">
              Once you generate and confirm a meal from your kitchen inventory, it will appear here
              with its exact macro totals and scale-ready weights.
            </p>
            <div className="mt-5">
              <Link
                to="/"
                className="inline-flex items-center gap-2 rounded-md bg-brand-primary px-4 py-2 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover"
              >
                <Sparkles className="h-4 w-4" />
                <span>Generate a Meal</span>
              </Link>
            </div>
          </section>
        )}

      {/* Chronological Confirmed Meal Cards */}
      {!historyQuery.isLoading &&
        !historyQuery.isError &&
        historyQuery.data &&
        historyQuery.data.length > 0 && (
          <div className="space-y-4">
            {historyQuery.data.map((item) => (
              <MealHistoryCard
                key={item.id}
                item={item}
                isPreparing={preparingMealId === item.id}
                isAnyPreparing={prepareMutation.isPending}
                onCookAgain={() => handleCookAgain(item)}
              />
            ))}
          </div>
        )}
    </div>
  );
}

interface MealHistoryCardProps {
  item: MealHistoryItemDto;
  isPreparing: boolean;
  isAnyPreparing: boolean;
  onCookAgain: () => void;
}

function MealHistoryCard({
  item,
  isPreparing,
  isAnyPreparing,
  onCookAgain,
}: MealHistoryCardProps) {
  const [ingredientsExpanded, setIngredientsExpanded] = useState(false);

  const missingTooltip = !item.canCookAgain
    ? item.missingIngredients.length > 0
      ? `Insufficient stock: ${item.missingIngredients
          .map((m) => `${m.ingredientName} (need ${formatGrams(m.deficitGrams)} more)`)
          .join(', ')}`
      : 'Insufficient inventory to cook this meal again'
    : undefined;

  return (
    <article
      aria-label={item.title}
      className="rounded-xl border border-border-subtle bg-surface p-card shadow-card"
    >
      {/* Top Row: Badges, Title, Timestamp, and Cook Again CTA */}
      <div className="flex flex-col gap-4 sm:flex-row sm:items-start sm:justify-between">
        <div className="min-w-0 space-y-2">
          <div className="flex flex-wrap items-center gap-2">
            <span className="inline-flex items-center rounded-pill border border-brand-border bg-brand-tint px-2.5 py-0.5 text-xs font-semibold text-brand-primary">
              {formatMealSlotLabel(item.mealSlot)}
            </span>

            {item.rescueSideTitle && (
              <span className="inline-flex items-center gap-1 rounded-pill border border-brand-accent/30 bg-brand-accentTint px-2.5 py-0.5 text-xs font-semibold text-brand-accentText">
                <Sparkles className="h-3 w-3" />
                <span>+ {item.rescueSideTitle}</span>
              </span>
            )}
          </div>

          <h2 className="text-lg font-semibold leading-snug text-ink-primary">{item.title}</h2>

          <div className="flex items-center gap-1.5 text-xs text-ink-muted">
            <CalendarClock className="h-3.5 w-3.5 shrink-0" />
            <time dateTime={item.cookedAt}>{formatCookedTimestamp(item.cookedAt)}</time>
          </div>
        </div>

        {/* Conditional Cook Again Button */}
        <div className="shrink-0">
          {item.canCookAgain ? (
            <button
              type="button"
              disabled={isAnyPreparing}
              aria-busy={isPreparing}
              onClick={onCookAgain}
              className="inline-flex w-full items-center justify-center gap-2 rounded-md bg-brand-primary px-4 py-2 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover disabled:cursor-not-allowed disabled:opacity-60 sm:w-auto"
            >
              {isPreparing ? (
                <>
                  <Loader2 className="h-4 w-4 animate-spin" />
                  <span>Preparing...</span>
                </>
              ) : (
                <>
                  <RotateCcw className="h-4 w-4" />
                  <span>Cook Again</span>
                </>
              )}
            </button>
          ) : (
            <button
              type="button"
              aria-disabled="true"
              title={missingTooltip}
              onClick={(event) => event.preventDefault()}
              className="inline-flex w-full cursor-not-allowed items-center justify-center gap-2 rounded-md border border-border-subtle bg-surface-muted px-4 py-2 text-sm font-medium text-ink-muted opacity-75 sm:w-auto"
            >
              <RotateCcw className="h-4 w-4" />
              <span>Cook Again</span>
            </button>
          )}
        </div>
      </div>

      {/* Macro Summary Pills */}
      <div className="mt-4 grid grid-cols-2 gap-2 sm:grid-cols-4">
        <div className="rounded-lg border border-border-subtle bg-surface-muted px-3 py-2">
          <div className="flex items-center gap-1 text-[11px] font-medium text-ink-muted">
            <Flame className="h-3 w-3 text-macro-calories" />
            <span>Calories</span>
          </div>
          <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-calories">
            {formatMacroValue(item.totalCalories)} kcal
          </div>
        </div>

        <div className="rounded-lg border border-border-subtle bg-surface-muted px-3 py-2">
          <div className="text-[11px] font-medium text-ink-muted">Protein</div>
          <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-protein">
            {formatMacroValue(item.totalProteinG)}g
          </div>
        </div>

        <div className="rounded-lg border border-border-subtle bg-surface-muted px-3 py-2">
          <div className="text-[11px] font-medium text-ink-muted">Carbs</div>
          <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-carbs">
            {formatMacroValue(item.totalCarbsG)}g
          </div>
        </div>

        <div className="rounded-lg border border-border-subtle bg-surface-muted px-3 py-2">
          <div className="text-[11px] font-medium text-ink-muted">Fats</div>
          <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-fats">
            {formatMacroValue(item.totalFatsG)}g
          </div>
        </div>
      </div>

      {/* Missing Ingredients Inline Callout */}
      {!item.canCookAgain && item.missingIngredients.length > 0 && (
        <div
          role="note"
          className="mt-3 rounded-lg border border-status-urgentBorder bg-status-urgentBg px-3.5 py-2.5 text-xs text-status-urgentText"
        >
          <div className="flex items-center gap-1.5 font-semibold">
            <AlertTriangle className="h-3.5 w-3.5 shrink-0" />
            <span>Missing stock to cook again:</span>
          </div>
          <ul className="mt-1.5 flex flex-wrap gap-2">
            {item.missingIngredients.map((missing) => (
              <li
                key={missing.ingredientId}
                className="tabular-nums inline-flex items-center rounded-pill border border-status-urgentBorder bg-surface px-2.5 py-0.5 text-[11px] font-medium text-status-urgentText"
              >
                {missing.ingredientName} (need {formatGrams(missing.deficitGrams)} more)
              </li>
            ))}
          </ul>
        </div>
      )}

      {/* Expandable / Collapsible Ingredient Gram List */}
      <div className="mt-4 border-t border-border-subtle pt-3">
        <button
          type="button"
          aria-expanded={ingredientsExpanded}
          onClick={() => setIngredientsExpanded((prev) => !prev)}
          className="flex w-full items-center justify-between rounded-md px-1 py-1 text-xs font-semibold uppercase tracking-wide text-ink-secondary transition-colors hover:text-ink-primary"
        >
          <span className="inline-flex items-center gap-1.5">
            <Scale className="h-3.5 w-3.5 text-ink-muted" />
            <span>
              Ingredients ({item.items.length})
            </span>
          </span>
          {ingredientsExpanded ? (
            <ChevronUp className="h-4 w-4 text-ink-muted" />
          ) : (
            <ChevronDown className="h-4 w-4 text-ink-muted" />
          )}
        </button>

        {ingredientsExpanded && (
          <ul className="mt-2 divide-y divide-border-subtle rounded-lg border border-border-subtle bg-surface-elevated">
            {item.items.map((entry: MealLogItemDto) => (
              <li
                key={entry.id}
                className="flex flex-wrap items-center justify-between gap-2 px-3 py-2 text-xs"
              >
                <div className="flex min-w-0 flex-wrap items-center gap-2">
                  <span className="font-medium text-ink-primary">{entry.ingredientName}</span>

                  <span className="inline-flex items-center rounded-pill border border-border-subtle bg-surface-muted px-2 py-0.5 text-[11px] font-medium text-ink-secondary">
                    {formatWeighingModeLabel(entry.weighingMode)}
                  </span>

                  {entry.isRescueItem && (
                    <span className="inline-flex items-center gap-1 rounded-pill border border-brand-accent/30 bg-brand-accentTint px-2 py-0.5 text-[11px] font-semibold text-brand-accentText">
                      <Sparkles className="h-2.5 w-2.5" />
                      <span>Rescue Item</span>
                    </span>
                  )}
                </div>

                <span className="tabular-nums shrink-0 font-semibold text-ink-primary">
                  {formatGrams(entry.gramsUsed)}
                </span>
              </li>
            ))}
          </ul>
        )}
      </div>
    </article>
  );
}
