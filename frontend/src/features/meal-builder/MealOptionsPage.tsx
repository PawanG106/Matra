import { useEffect, useRef, useState } from 'react';
import {
  AlertCircle,
  ArrowLeft,
  Check,
  Clock,
  Flame,
  Loader2,
  Scale,
  Sparkles,
  Utensils,
} from 'lucide-react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Link, useLocation, useNavigate } from 'react-router-dom';
import { useToast } from '../../components/ToastContext';
import {
  ApiError,
  apiClient,
  type ConfirmMealRequest,
  type DietaryPreference,
  type MealGenerationResponse,
  type MealOptionDto,
  type RescueCheckResponse,
  type RescueSideDishDto,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import { LeftoverRescueModal } from './LeftoverRescueModal';
import { MacroShortfallBanner } from './MacroShortfallBanner';
import { StickyConfirmationBar } from './StickyConfirmationBar';
import { formatGrams, formatMacroValue, getScaleReadyBadge } from './meal-formatters';
import {
  clearMealSession,
  formatMealSlotLabel,
  loadMealSession,
  saveMealSession,
} from './meal-session';

interface MealOptionsLocationState {
  mealSession?: MealGenerationResponse;
}

function formatDietaryLabel(preference: DietaryPreference): string {
  switch (preference) {
    case 'NON_VEG':
      return 'Non-Veg';
    case 'VEGAN':
      return 'Vegan';
    case 'VEG':
      return 'Veg';
    default:
      return preference;
  }
}

export function MealOptionsPage() {
  const location = useLocation();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { showToast } = useToast();

  const state = (location.state as MealOptionsLocationState | null) ?? null;
  const initialSession = state?.mealSession ?? loadMealSession();

  const [mealSession, setMealSession] = useState<MealGenerationResponse | null>(initialSession);
  const [isHydrating, setIsHydrating] = useState<boolean>(() => !initialSession);
  const [selectedOptionIndex, setSelectedOptionIndex] = useState<number | null>(
    () => initialSession?.selectedOptionIndex ?? null,
  );
  const [acceptedSideDish, setAcceptedSideDish] = useState<RescueSideDishDto | null>(
    () => initialSession?.rescueSideDish ?? null,
  );
  const [checkingOptionIndex, setCheckingOptionIndex] = useState<number | null>(null);
  const [rescueError, setRescueError] = useState<string | null>(null);
  const [pendingRescue, setPendingRescue] = useState<RescueCheckResponse | null>(null);
  const [confirmError, setConfirmError] = useState<string | null>(null);
  const [idempotencyKey, setIdempotencyKey] = useState<string | null>(null);
  const autoSelectedSessionRef = useRef<string | null>(null);

  const includeRescueSideDish = Boolean(acceptedSideDish);
  const selectionSignature =
    mealSession && selectedOptionIndex !== null
      ? `${mealSession.sessionId}:${selectedOptionIndex}:${includeRescueSideDish}`
      : null;

  useEffect(() => {
    if (!selectionSignature) {
      setIdempotencyKey(null);
      return;
    }
    setIdempotencyKey(crypto.randomUUID());
  }, [selectionSignature]);

  const confirmMutation = useMutation({
    mutationFn: ({ payload, key }: { payload: ConfirmMealRequest; key: string }) =>
      apiClient.meals.confirm(payload, key),
    onSuccess: async (loggedMeal) => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: queryKeys.dashboard.summary }),
        queryClient.invalidateQueries({ queryKey: queryKeys.dashboard.all }),
        queryClient.invalidateQueries({ queryKey: queryKeys.inventory.all }),
        queryClient.invalidateQueries({ queryKey: queryKeys.grocery.list }),
        queryClient.invalidateQueries({ queryKey: queryKeys.meals.all }),
        queryClient.invalidateQueries({ queryKey: queryKeys.meals.history }),
        queryClient.invalidateQueries({ queryKey: queryKeys.history.all }),
      ]);

      clearMealSession(mealSession?.sessionId);

      showToast({
        title: 'Meal logged to your diary',
        description: `${loggedMeal.title}${
          loggedMeal.rescueSideTitle ? ` + ${loggedMeal.rescueSideTitle}` : ''
        } · ${Math.round(loggedMeal.totalCalories)} kcal · ${Math.round(loggedMeal.totalProteinG)}g protein`,
      });

      navigate('/', { replace: true });
    },
    onError: (error) => {
      if (error instanceof ApiError) {
        if (error.status === 409) {
          setConfirmError(
            error.message ||
              'Inventory or meal session conflict: an ingredient batch may have changed. Please review your selection or generate fresh options.',
          );
          return;
        }
        setConfirmError(error.message || 'Unable to confirm and log this meal. Please try again.');
        return;
      }
      setConfirmError('Unable to confirm and log this meal right now. Please try again.');
    },
  });

  useEffect(() => {
    if (mealSession) {
      setIsHydrating(false);
      return;
    }

    let isCancelled = false;
    setIsHydrating(true);

    apiClient.meals
      .getActiveSession()
      .then((activeSession) => {
        if (isCancelled) return;
        if (activeSession && activeSession.options.length > 0) {
          saveMealSession(activeSession);
          setMealSession(activeSession);
          setSelectedOptionIndex(activeSession.selectedOptionIndex ?? null);
          setAcceptedSideDish(activeSession.rescueSideDish ?? null);
          setIsHydrating(false);
          return;
        }
        navigate('/', { replace: true });
      })
      .catch(() => {
        if (isCancelled) return;
        navigate('/', { replace: true });
      });

    return () => {
      isCancelled = true;
    };
  }, [mealSession, navigate]);

  const sessionId = mealSession?.sessionId ?? null;
  const singleOption =
    mealSession && mealSession.options.length === 1 ? mealSession.options[0] : null;

  useEffect(() => {
    if (!sessionId || !singleOption || selectedOptionIndex !== null) {
      return;
    }
    if (autoSelectedSessionRef.current === sessionId) {
      return;
    }
    autoSelectedSessionRef.current = sessionId;
    void handleSelectOption(singleOption);
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [sessionId, singleOption, selectedOptionIndex]);

  if (isHydrating) {
    return (
      <section className="mx-auto max-w-xl rounded-xl border border-border-subtle bg-surface p-card text-center shadow-card">
        <div className="mx-auto flex h-11 w-11 items-center justify-center rounded-full bg-surface-muted text-brand-primary">
          <Loader2 className="h-5 w-5 animate-spin" />
        </div>
        <h1 className="mt-4 text-lg font-semibold text-ink-primary">
          Restoring Your Meal Session
        </h1>
        <p className="mt-1.5 text-sm text-ink-secondary">
          Checking for active generated meal options...
        </p>
      </section>
    );
  }

  if (!mealSession || mealSession.options.length === 0) {
    return null;
  }

  const selectedOption =
    selectedOptionIndex !== null
      ? (mealSession.options.find((opt) => opt.optionIndex === selectedOptionIndex) ?? null)
      : null;

  async function handleSelectOption(option: MealOptionDto) {
    if (!mealSession || checkingOptionIndex !== null || confirmMutation.isPending) {
      return;
    }

    setRescueError(null);
    setConfirmError(null);
    setCheckingOptionIndex(option.optionIndex);

    try {
      const result = await apiClient.meals.checkRescue(mealSession.sessionId, option.optionIndex);
      if (result.rescueTriggered && result.sideDish) {
        setPendingRescue(result);
      } else {
        setSelectedOptionIndex(option.optionIndex);
        setAcceptedSideDish(null);
        setPendingRescue(null);
        saveMealSession({
          ...mealSession,
          selectedOptionIndex: option.optionIndex,
          rescueSideDish: null,
        });
      }
    } catch (error) {
      const message =
        error instanceof ApiError
          ? error.message || 'Your meal session may have expired. Please generate fresh options.'
          : 'Unable to check leftover rescue right now. Please try again.';
      setRescueError(message);
    } finally {
      setCheckingOptionIndex(null);
    }
  }

  function handleAddSideDish() {
    if (!pendingRescue || !pendingRescue.sideDish || !mealSession) return;
    setConfirmError(null);
    setSelectedOptionIndex(pendingRescue.selectedOptionIndex);
    setAcceptedSideDish(pendingRescue.sideDish);
    setPendingRescue(null);
    saveMealSession({
      ...mealSession,
      selectedOptionIndex: pendingRescue.selectedOptionIndex,
      rescueSideDish: pendingRescue.sideDish,
    });
  }

  function handleSkipSideDish() {
    if (!pendingRescue || !mealSession) return;
    setConfirmError(null);
    setSelectedOptionIndex(pendingRescue.selectedOptionIndex);
    setAcceptedSideDish(null);
    setPendingRescue(null);
    saveMealSession({
      ...mealSession,
      selectedOptionIndex: pendingRescue.selectedOptionIndex,
      rescueSideDish: null,
    });
  }

  function handleConfirmAndCook() {
    if (!mealSession || !selectedOption || confirmMutation.isPending) {
      return;
    }

    setConfirmError(null);
    const activeKey = idempotencyKey ?? crypto.randomUUID();
    if (!idempotencyKey) {
      setIdempotencyKey(activeKey);
    }

    confirmMutation.mutate({
      payload: {
        sessionId: mealSession.sessionId,
        selectedOptionIndex: selectedOption.optionIndex,
        includeRescueSideDish,
        idempotencyKey: activeKey,
      },
      key: activeKey,
    });
  }

  return (
    <div className={`space-y-4 ${selectedOption ? 'pb-24' : ''}`}>
      {/* Context Header */}
      <section
        aria-label="Meal generation context"
        className="rounded-xl border border-border-subtle bg-surface p-card shadow-card"
      >
        <div className="flex flex-col gap-4 lg:flex-row lg:items-center lg:justify-between">
          <div className="space-y-2">
            <div className="flex flex-wrap items-center gap-2">
              <Link
                to="/"
                className="inline-flex items-center gap-1.5 rounded-md border border-border-subtle bg-surface-muted px-2.5 py-1 text-xs font-medium text-ink-secondary transition-colors hover:border-border-strong hover:text-ink-primary"
              >
                <ArrowLeft className="h-3.5 w-3.5" />
                <span>Back to Dashboard</span>
              </Link>

              <span className="inline-flex items-center rounded-pill border border-brand-border bg-brand-tint px-2.5 py-0.5 text-xs font-semibold text-brand-primary">
                {formatMealSlotLabel(mealSession.mealSlot)}
              </span>

              <span className="inline-flex items-center rounded-pill border border-status-freshBorder bg-status-freshBg px-2.5 py-0.5 text-xs font-semibold text-status-freshText">
                {formatDietaryLabel(mealSession.dietaryPreference)} Lock
              </span>

              {mealSession.prioritizeExpiring && (
                <span className="inline-flex items-center gap-1 rounded-pill border border-status-urgentBorder bg-status-urgentBadge px-2.5 py-0.5 text-xs font-semibold text-status-urgentText">
                  <Sparkles className="h-3 w-3" />
                  <span>Expiring Prioritized</span>
                </span>
              )}
            </div>

            <h1 className="text-xl font-semibold text-ink-primary">
              Choose Your {formatMealSlotLabel(mealSession.mealSlot)}
            </h1>
          </div>

          {/* Remaining Macro Budget */}
          <div className="rounded-lg border border-border-subtle bg-surface-muted px-3.5 py-2.5">
            <div className="text-[11px] font-semibold uppercase tracking-wide text-ink-muted">
              Remaining Daily Macro Budget
            </div>
            <div className="mt-1.5 flex flex-wrap items-center gap-4 text-sm">
              <div className="tabular-nums">
                <span className="font-semibold text-macro-calories">
                  {formatMacroValue(mealSession.remainingBudget.calories)}
                </span>{' '}
                <span className="text-xs text-ink-muted">kcal</span>
              </div>
              <div className="tabular-nums">
                <span className="font-semibold text-macro-protein">
                  {formatMacroValue(mealSession.remainingBudget.proteinG)}g
                </span>{' '}
                <span className="text-xs text-ink-muted">P</span>
              </div>
              <div className="tabular-nums">
                <span className="font-semibold text-macro-carbs">
                  {formatMacroValue(mealSession.remainingBudget.carbsG)}g
                </span>{' '}
                <span className="text-xs text-ink-muted">C</span>
              </div>
              <div className="tabular-nums">
                <span className="font-semibold text-macro-fats">
                  {formatMacroValue(mealSession.remainingBudget.fatsG)}g
                </span>{' '}
                <span className="text-xs text-ink-muted">F</span>
              </div>
            </div>
          </div>
        </div>
      </section>

      {/* Macro Shortfall Banner */}
      {(mealSession.shortfallProteinG ?? 0) > 0 && (
        <MacroShortfallBanner
          key={mealSession.sessionId}
          shortfallProteinG={mealSession.shortfallProteinG ?? 0}
          shortfallCalories={mealSession.shortfallCalories}
          recommendedProteinStaples={mealSession.recommendedProteinStaples}
        />
      )}

      {/* Inline Error Banner */}
      {rescueError && (
        <div
          role="alert"
          className="flex items-start gap-2.5 rounded-lg border border-status-urgentBorder bg-status-urgentBg px-4 py-3 text-sm text-status-urgentText"
        >
          <AlertCircle className="mt-0.5 h-4 w-4 shrink-0" />
          <div className="flex-1">{rescueError}</div>
        </div>
      )}

      {/* Meal Options Grid */}
      <div
        className={
          mealSession.options.length === 1
            ? 'grid grid-cols-1 gap-4 lg:max-w-2xl'
            : 'grid grid-cols-1 gap-4 lg:grid-cols-3'
        }
      >
        {mealSession.options.map((option) => (
          <MealOptionCard
            key={option.optionIndex}
            option={option}
            isSelected={selectedOptionIndex === option.optionIndex}
            isChecking={checkingOptionIndex === option.optionIndex}
            isDisabled={checkingOptionIndex !== null || confirmMutation.isPending}
            onSelect={() => handleSelectOption(option)}
          />
        ))}
      </div>

      {/* Sticky Bottom Confirmation Bar */}
      {selectedOption && !pendingRescue && (
        <StickyConfirmationBar
          selectedMeal={selectedOption}
          acceptedSideDish={acceptedSideDish}
          onConfirmAndCook={handleConfirmAndCook}
          isSubmitting={confirmMutation.isPending}
          error={confirmError}
        />
      )}

      {/* Leftover Rescue Modal */}
      {pendingRescue?.sideDish && (
        <LeftoverRescueModal
          isOpen={Boolean(pendingRescue?.rescueTriggered && pendingRescue.sideDish)}
          leftoverIngredientName={pendingRescue.leftoverIngredientName}
          leftoverGrams={pendingRescue.leftoverGrams}
          sideDish={pendingRescue.sideDish}
          onAddSideDish={handleAddSideDish}
          onSkip={handleSkipSideDish}
        />
      )}
    </div>
  );
}

interface MealOptionCardProps {
  option: MealOptionDto;
  isSelected: boolean;
  isChecking: boolean;
  isDisabled: boolean;
  onSelect: () => void;
}

function MealOptionCard({
  option,
  isSelected,
  isChecking,
  isDisabled,
  onSelect,
}: MealOptionCardProps) {
  const cookingFats = option.cookingFats ?? option.untrackedFats;

  return (
    <article
      aria-label={option.title}
      className={`flex flex-col justify-between rounded-xl border bg-surface p-card shadow-card transition-colors ${
        isSelected ? 'border-brand-primary bg-surface-elevated' : 'border-border-subtle'
      }`}
    >
      <div className="space-y-4">
        {/* Card Header: Title, Prep Time, Expiring Badge */}
        <div className="space-y-2">
          <div className="flex flex-wrap items-center justify-between gap-2">
            <span className="tabular-nums inline-flex items-center gap-1 rounded-pill bg-surface-chip px-2.5 py-0.5 text-xs font-medium text-ink-secondary">
              <Clock className="h-3.5 w-3.5 text-ink-muted" />
              <span>{option.prepTimeMinutes} min</span>
            </span>

            {option.usesExpiringItems && (
              <span className="inline-flex items-center gap-1 rounded-pill border border-status-urgentBorder bg-status-urgentBadge px-2.5 py-0.5 text-xs font-semibold text-status-urgentText">
                <Sparkles className="h-3 w-3" />
                <span>Expiring Priority</span>
              </span>
            )}
          </div>

          <h2 className="text-base font-semibold leading-snug text-ink-primary">{option.title}</h2>

          {option.usesExpiringItems && option.expiringIngredientsUsed.length > 0 && (
            <p className="text-xs text-status-urgentText">
              Uses expiring: {option.expiringIngredientsUsed.join(', ')}
            </p>
          )}
        </div>

        {/* Macro Breakdown */}
        <div className="grid grid-cols-4 gap-2 rounded-lg border border-border-subtle bg-surface-muted p-2.5 text-center">
          <div>
            <div className="flex items-center justify-center gap-1 text-[11px] font-medium text-ink-muted">
              <Flame className="h-3 w-3 text-macro-calories" />
              <span>Cal</span>
            </div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-calories">
              {formatMacroValue(option.macros.calories)}
            </div>
          </div>

          <div>
            <div className="text-[11px] font-medium text-ink-muted">Protein</div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-protein">
              {formatMacroValue(option.macros.proteinG)}g
            </div>
          </div>

          <div>
            <div className="text-[11px] font-medium text-ink-muted">Carbs</div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-carbs">
              {formatMacroValue(option.macros.carbsG)}g
            </div>
          </div>

          <div>
            <div className="text-[11px] font-medium text-ink-muted">Fats</div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-macro-fats">
              {formatMacroValue(option.macros.fatsG)}g
            </div>
          </div>
        </div>

        {/* Scale-Ready Ingredient List */}
        <div>
          <div className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-ink-muted">
            <Scale className="h-3.5 w-3.5" />
            <span>Scale-Ready Ingredients</span>
          </div>

          <ul className="mt-2 divide-y divide-border-subtle rounded-lg border border-border-subtle bg-surface-elevated">
            {option.ingredients.map((ingredient) => {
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

          {cookingFats.length > 0 && (
            <ul className="mt-2 space-y-1">
              {cookingFats.map((fat, idx) => (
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

        {/* Numbered Cooking Steps */}
        <div>
          <div className="flex items-center gap-1.5 text-xs font-semibold uppercase tracking-wide text-ink-muted">
            <Utensils className="h-3.5 w-3.5" />
            <span>Cooking Steps</span>
          </div>
          <ol className="mt-2 space-y-1.5 text-xs text-ink-secondary">
            {option.cookingSteps.map((step, index) => (
              <li key={index} className="flex items-start gap-2">
                <span className="tabular-nums mt-0.5 flex h-4 w-4 shrink-0 items-center justify-center rounded-full bg-surface-chip text-[11px] font-semibold text-ink-primary">
                  {index + 1}
                </span>
                <span className="leading-relaxed">{step}</span>
              </li>
            ))}
          </ol>
        </div>
      </div>

      {/* Select This Meal CTA */}
      <div className="mt-5 pt-2">
        <button
          type="button"
          aria-pressed={isSelected}
          disabled={isDisabled}
          onClick={onSelect}
          className={`inline-flex w-full items-center justify-center gap-2 rounded-md px-4 py-2.5 text-sm font-medium transition-colors disabled:cursor-not-allowed disabled:opacity-60 ${
            isSelected
              ? 'bg-brand-primary text-ink-onBrand hover:bg-brand-hover'
              : 'border border-brand-border bg-brand-tint text-brand-primary hover:bg-brand-tintHover'
          }`}
        >
          {isChecking ? (
            <>
              <Loader2 className="h-4 w-4 animate-spin" />
              <span>Checking leftovers...</span>
            </>
          ) : isSelected ? (
            <>
              <Check className="h-4 w-4" />
              <span>Selected</span>
            </>
          ) : (
            <span>Select This Meal</span>
          )}
        </button>
      </div>
    </article>
  );
}
