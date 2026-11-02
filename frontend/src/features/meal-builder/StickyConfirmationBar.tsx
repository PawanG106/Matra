import { AlertCircle, Flame, Loader2, Sparkles, UtensilsCrossed } from 'lucide-react';
import type { MealOptionDto, RescueSideDishDto } from '../../lib/api-client';
import { combineMacros, formatMacroValue } from './meal-formatters';

export interface StickyConfirmationBarProps {
  selectedMeal: MealOptionDto;
  acceptedSideDish: RescueSideDishDto | null;
  onConfirmAndCook: () => void;
  isSubmitting?: boolean;
  error?: string | null;
}

export function StickyConfirmationBar({
  selectedMeal,
  acceptedSideDish,
  onConfirmAndCook,
  isSubmitting = false,
  error = null,
}: StickyConfirmationBarProps) {
  const combinedMacros = combineMacros(selectedMeal.macros, acceptedSideDish);

  return (
    <div
      role="region"
      aria-label="Selected meal confirmation"
      className="sticky bottom-4 z-30 rounded-xl border border-brand-border bg-surface p-4 shadow-drawer"
    >
      {error && (
        <div
          role="alert"
          className="mb-3 flex items-start gap-2 rounded-lg border border-status-urgentBorder bg-status-urgentBg px-3 py-2 text-xs font-medium text-status-urgentText sm:text-sm"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
          <span>{error}</span>
        </div>
      )}

      <div className="flex flex-col gap-3 lg:flex-row lg:items-center lg:justify-between">
        {/* Selected Meal Title + Optional Rescue Side Dish Badge */}
        <div className="min-w-0 space-y-1">
          <div className="text-[11px] font-semibold uppercase tracking-wide text-ink-muted">
            Ready to Cook
          </div>
          <div className="flex flex-wrap items-center gap-2">
            <span className="truncate text-sm font-semibold text-ink-primary sm:text-base">
              {selectedMeal.title}
            </span>
            {acceptedSideDish && (
              <span className="inline-flex items-center gap-1 rounded-pill border border-brand-border bg-brand-tint px-2.5 py-0.5 text-xs font-semibold text-brand-primary">
                <Sparkles className="h-3 w-3" />
                <span>+ {acceptedSideDish.title}</span>
              </span>
            )}
          </div>
        </div>

        {/* Combined Macros + Primary CTA */}
        <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between lg:justify-end">
          <div className="flex flex-wrap items-center gap-3 rounded-lg border border-border-subtle bg-surface-muted px-3 py-2 text-xs sm:gap-4 sm:text-sm">
            <div className="tabular-nums flex items-center gap-1">
              <Flame className="h-3.5 w-3.5 text-macro-calories" />
              <span className="font-semibold text-macro-calories">
                {formatMacroValue(combinedMacros.calories)}
              </span>
              <span className="text-xs text-ink-muted">kcal</span>
            </div>

            <div className="tabular-nums">
              <span className="font-semibold text-macro-protein">
                {formatMacroValue(combinedMacros.proteinG)}g
              </span>{' '}
              <span className="text-xs text-ink-muted">P</span>
            </div>

            <div className="tabular-nums">
              <span className="font-semibold text-macro-carbs">
                {formatMacroValue(combinedMacros.carbsG)}g
              </span>{' '}
              <span className="text-xs text-ink-muted">C</span>
            </div>

            <div className="tabular-nums">
              <span className="font-semibold text-macro-fats">
                {formatMacroValue(combinedMacros.fatsG)}g
              </span>{' '}
              <span className="text-xs text-ink-muted">F</span>
            </div>
          </div>

          <button
            type="button"
            disabled={isSubmitting}
            aria-busy={isSubmitting}
            aria-live="polite"
            onClick={onConfirmAndCook}
            className="inline-flex shrink-0 items-center justify-center gap-2 rounded-md bg-brand-primary px-5 py-2.5 text-sm font-semibold text-ink-onBrand transition-colors hover:bg-brand-hover disabled:cursor-not-allowed disabled:opacity-70"
          >
            {isSubmitting ? (
              <>
                <Loader2 className="h-4 w-4 animate-spin" />
                <span>Confirming...</span>
              </>
            ) : (
              <>
                <UtensilsCrossed className="h-4 w-4" />
                <span>Confirm &amp; Cook</span>
              </>
            )}
          </button>
        </div>
      </div>
    </div>
  );
}
