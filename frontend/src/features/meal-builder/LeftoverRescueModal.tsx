import { useEffect, useId } from 'react';
import { Clock, Flame, Plus, Scale, Sparkles, Utensils, X } from 'lucide-react';
import type { RescueSideDishDto } from '../../lib/api-client';
import { formatGrams, formatMacroValue, getScaleReadyBadge } from './meal-formatters';

export interface LeftoverRescueModalProps {
  isOpen: boolean;
  leftoverIngredientName: string | null;
  leftoverGrams: number | null;
  sideDish: RescueSideDishDto;
  onAddSideDish: () => void;
  onSkip: () => void;
}

export function LeftoverRescueModal({
  isOpen,
  leftoverIngredientName,
  leftoverGrams,
  sideDish,
  onAddSideDish,
  onSkip,
}: LeftoverRescueModalProps) {
  const titleId = useId();
  const descriptionId = useId();

  useEffect(() => {
    if (!isOpen) return;

    function handleKeyDown(event: KeyboardEvent) {
      if (event.key === 'Escape' && !event.defaultPrevented) {
        event.preventDefault();
        onSkip();
      }
    }

    window.addEventListener('keydown', handleKeyDown);
    return () => window.removeEventListener('keydown', handleKeyDown);
  }, [isOpen, onSkip]);

  if (!isOpen) {
    return null;
  }

  const ingredientLabel = leftoverIngredientName ?? 'ingredient';
  const leftoverWeightLabel = formatGrams(leftoverGrams ?? 0);
  const proteinBoost = Math.round(sideDish.macros.proteinG);

  return (
    <div
      className="fixed inset-0 z-50 flex items-center justify-center bg-ink-primary/40 p-4 backdrop-blur-[1px]"
      onMouseDown={(event) => {
        if (event.target === event.currentTarget) {
          onSkip();
        }
      }}
    >
      <div
        role="dialog"
        aria-modal="true"
        aria-labelledby={titleId}
        aria-describedby={descriptionId}
        className="flex max-h-[90vh] w-full max-w-xl flex-col rounded-xl border border-border-subtle bg-surface shadow-drawer"
      >
        {/* Modal Header */}
        <div className="flex items-start justify-between gap-3 border-b border-border-subtle p-card pb-3.5">
          <div className="flex items-center gap-2.5">
            <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-md bg-status-urgentBadge text-status-urgentText">
              <Sparkles className="h-4 w-4" />
            </div>
            <div>
              <h2 id={titleId} className="text-base font-semibold text-ink-primary">
                Quick Leftover Rescue
              </h2>
              <p id={descriptionId} className="text-xs text-ink-secondary">
                Pair a fast high-protein side dish so nothing in your fridge goes to waste.
              </p>
            </div>
          </div>

          <button
            type="button"
            onClick={onSkip}
            aria-label="Skip and close modal"
            className="rounded-md p-1.5 text-ink-muted transition-colors hover:bg-surface-muted hover:text-ink-primary"
          >
            <X className="h-4 w-4" />
          </button>
        </div>

        {/* Scrollable Content */}
        <div className="flex-1 space-y-4 overflow-y-auto p-card">
          {/* Leftover Highlight Badge */}
          <div className="flex items-start gap-2.5 rounded-lg border border-status-urgentBorder bg-status-urgentBg px-3.5 py-2.5 text-xs font-medium text-status-urgentText">
            <Sparkles className="mt-0.5 h-4 w-4 shrink-0" />
            <p className="leading-relaxed">
              <span className="tabular-nums font-semibold">{leftoverWeightLabel}</span>{' '}
              <span className="font-semibold">{ingredientLabel}</span> left in your fridge — rescue
              it before it spoils!
            </p>
          </div>

          {/* Side Dish Card */}
          <section
            aria-label={sideDish.title}
            className="space-y-4 rounded-xl border border-border-subtle bg-surface-elevated p-4"
          >
            <div className="space-y-2">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <span className="tabular-nums inline-flex items-center gap-1 rounded-pill bg-surface-chip px-2.5 py-0.5 text-xs font-medium text-ink-secondary">
                  <Clock className="h-3.5 w-3.5 text-ink-muted" />
                  <span>{sideDish.prepTimeMinutes} min</span>
                </span>

                <span className="inline-flex items-center rounded-pill border border-brand-border bg-brand-tint px-2.5 py-0.5 text-xs font-semibold text-brand-primary">
                  High-Protein Side Dish
                </span>
              </div>

              <h3 className="text-base font-semibold leading-snug text-ink-primary">
                {sideDish.title}
              </h3>
            </div>

            {/* Macro Breakdown */}
            <div className="grid grid-cols-4 gap-2 rounded-lg border border-border-subtle bg-surface-muted p-2.5 text-center">
              <div>
                <div className="flex items-center justify-center gap-1 text-[11px] font-medium text-ink-muted">
                  <Flame className="h-3 w-3 text-macro-calories" />
                  <span>Cal</span>
                </div>
                <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-calories">
                  {formatMacroValue(sideDish.macros.calories)}
                </div>
              </div>

              <div>
                <div className="text-[11px] font-medium text-ink-muted">Protein</div>
                <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-protein">
                  {formatMacroValue(sideDish.macros.proteinG)}g
                </div>
              </div>

              <div>
                <div className="text-[11px] font-medium text-ink-muted">Carbs</div>
                <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-carbs">
                  {formatMacroValue(sideDish.macros.carbsG)}g
                </div>
              </div>

              <div>
                <div className="text-[11px] font-medium text-ink-muted">Fats</div>
                <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-fats">
                  {formatMacroValue(sideDish.macros.fatsG)}g
                </div>
              </div>
            </div>

            {/* Scale-Ready Ingredient Weights */}
            <div>
              <div className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-ink-muted">
                <Scale className="h-3.5 w-3.5" />
                <span>Scale-Ready Ingredients</span>
              </div>

              <ul className="mt-2 divide-y divide-border-subtle rounded-lg border border-border-subtle bg-surface">
                {sideDish.ingredients.map((ingredient) => {
                  const badge = getScaleReadyBadge(ingredient);
                  return (
                    <li
                      key={`${ingredient.ingredientId}-${ingredient.weighingMode}`}
                      className="flex items-start justify-between gap-2 px-3 py-2 text-xs"
                    >
                      <div className="min-w-0 space-y-1">
                        <div className="font-medium text-ink-primary">{ingredient.name}</div>
                        <span
                          className={`tabular-nums inline-flex items-center rounded-pill border px-2 py-0.5 text-[11px] font-medium ${
                            badge.isSoakBoil
                              ? 'border-brand-accent/30 bg-brand-accentTint text-brand-accentText'
                              : 'border-border-subtle bg-surface-muted text-ink-secondary'
                          }`}
                        >
                          {badge.label}
                        </span>
                      </div>
                      <span className="tabular-nums shrink-0 font-semibold text-ink-primary">
                        {formatGrams(ingredient.displayGramsToWeigh)}
                      </span>
                    </li>
                  );
                })}
              </ul>

              {sideDish.untrackedFats.length > 0 && (
                <ul className="mt-2 space-y-1">
                  {sideDish.untrackedFats.map((fat, idx) => (
                    <li
                      key={`${fat.fatName}-${idx}`}
                      className="tabular-nums flex items-center justify-between rounded-md border border-status-soonAccent/30 bg-status-soonBg px-2.5 py-1.5 text-xs font-medium text-status-soonText"
                    >
                      <span>
                        Includes {formatGrams(fat.grams)} {fat.fatName} &bull; included in macros
                      </span>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            {/* Numbered Prep Steps */}
            <div>
              <div className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-ink-muted">
                <Utensils className="h-3.5 w-3.5" />
                <span>Prep Steps</span>
              </div>
              <ol className="mt-2 space-y-1.5 text-xs text-ink-secondary">
                {sideDish.cookingSteps.map((step, index) => (
                  <li key={index} className="flex items-start gap-2">
                    <span className="tabular-nums mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded-full bg-surface-chip text-[11px] font-semibold text-ink-primary">
                      {index + 1}
                    </span>
                    <span className="leading-relaxed">{step}</span>
                  </li>
                ))}
              </ol>
            </div>
          </section>
        </div>

        {/* Footer CTAs */}
        <div className="flex flex-col-reverse gap-2.5 border-t border-border-subtle p-card pt-3.5 sm:flex-row sm:items-center sm:justify-end">
          <button
            type="button"
            onClick={onSkip}
            className="inline-flex items-center justify-center rounded-md border border-border-subtle bg-surface px-4 py-2 text-sm font-medium text-ink-secondary transition-colors hover:bg-surface-muted hover:text-ink-primary"
          >
            Skip &amp; Proceed
          </button>
          <button
            type="button"
            onClick={onAddSideDish}
            className="tabular-nums inline-flex items-center justify-center gap-1.5 rounded-md bg-brand-primary px-4 py-2 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover"
          >
            <Plus className="h-4 w-4" />
            <span>Add Side Dish (+{proteinBoost}g Protein)</span>
          </button>
        </div>
      </div>
    </div>
  );
}
