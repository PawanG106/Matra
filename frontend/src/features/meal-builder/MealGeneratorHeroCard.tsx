import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { AlertCircle, Clock, Loader2, Sparkles, UtensilsCrossed } from 'lucide-react';
import { useNavigate } from 'react-router-dom';
import { useToast } from '../../components/ToastContext';
import {
  ApiError,
  apiClient,
  type MealGenerationResponse,
  type MealSlot,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import {
  MEAL_SLOT_OPTIONS,
  clearMealSession,
  formatMealSlotLabel,
  loadMealSession,
  saveMealSession,
} from './meal-session';

export interface MealGeneratorHeroCardProps {
  prioritizeExpiring: boolean;
  onTogglePrioritizeExpiring: (nextValue: boolean) => void;
  urgentExpiringCount?: number;
}

export function MealGeneratorHeroCard({
  prioritizeExpiring,
  onTogglePrioritizeExpiring,
  urgentExpiringCount = 0,
}: MealGeneratorHeroCardProps) {
  const [selectedSlot, setSelectedSlot] = useState<MealSlot>('BREAKFAST');
  const [localSession, setLocalSession] = useState<MealGenerationResponse | null>(() =>
    loadMealSession(),
  );
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { showToast } = useToast();

  const activeSessionQuery = useQuery({
    queryKey: queryKeys.meals.activeSession,
    queryFn: apiClient.meals.getActiveSession,
  });

  useEffect(() => {
    if (activeSessionQuery.data && activeSessionQuery.data.options.length > 0) {
      saveMealSession(activeSessionQuery.data);
      setLocalSession(activeSessionQuery.data);
    }
  }, [activeSessionQuery.data]);

  const activeSession =
    (activeSessionQuery.data && activeSessionQuery.data.options.length > 0
      ? activeSessionQuery.data
      : null) ??
    (localSession && localSession.options.length > 0 ? localSession : null);

  const selectedSlotLabel =
    MEAL_SLOT_OPTIONS.find((slot) => slot.value === selectedSlot)?.label ?? selectedSlot;

  const generateMutation = useMutation({
    mutationFn: apiClient.meals.generate,
    onSuccess: (response) => {
      saveMealSession(response);
      setLocalSession(response);
      queryClient.setQueryData(queryKeys.meals.activeSession, response);
      navigate('/meals/options', {
        state: { mealSession: response },
      });
    },
    onError: (error) => {
      if (error instanceof ApiError && error.status === 429) {
        showToast({
          title: `Daily limit reached for ${selectedSlotLabel}`,
          description:
            error.message ||
            'You have already generated your allowed meal for this slot today.',
        });
      }
    },
  });

  const discardMutation = useMutation({
    mutationFn: apiClient.meals.discardActiveSession,
    onSuccess: () => {
      clearMealSession(activeSession?.sessionId);
      setLocalSession(null);
      queryClient.setQueryData(queryKeys.meals.activeSession, null);
      void queryClient.invalidateQueries({ queryKey: queryKeys.meals.activeSession });
    },
    onError: (error) => {
      showToast({
        title: 'Unable to discard meal session',
        description:
          error instanceof ApiError
            ? error.message
            : 'Please try again in a moment.',
      });
    },
  });

  const handleResumeSession = () => {
    if (!activeSession) return;
    saveMealSession(activeSession);
    navigate('/meals/options', {
      state: { mealSession: activeSession },
    });
  };

  const handleDiscardSession = () => {
    if (discardMutation.isPending) return;
    discardMutation.mutate();
  };

  const handleGenerate = () => {
    generateMutation.mutate({
      mealSlot: selectedSlot,
      prioritizeExpiring,
    });
  };

  const isRateLimited =
    generateMutation.isError &&
    generateMutation.error instanceof ApiError &&
    generateMutation.error.status === 429;

  const errorMessage = generateMutation.isError
    ? generateMutation.error instanceof ApiError
      ? generateMutation.error.message
      : 'Unable to generate meal options right now. Please try again.'
    : null;

  return (
    <section
      aria-label="Meal Generator"
      className="flex flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card"
    >
      <div className="space-y-4">
        <div className="flex items-start justify-between gap-2">
          <div>
            <div className="flex items-center gap-2">
              <UtensilsCrossed className="h-4 w-4 text-brand-accent" />
              <h2 className="text-base font-semibold text-ink-primary">Meal Generator</h2>
            </div>
            <p className="mt-1 text-sm text-ink-secondary">
              Build 3 macro-fitted options from your kitchen stock and dietary lock.
            </p>
          </div>
        </div>

        {/* Inline Active Meal Session Resume Strip */}
        {activeSession && (
          <div
            role="region"
            aria-label="Active meal session"
            style={{
              backgroundColor: 'var(--brand-primary-tint)',
              borderColor: 'var(--brand-primary-border)',
            }}
            className="rounded-lg border px-3.5 py-3"
          >
            <div className="flex flex-col gap-2.5">
              <div className="flex items-center justify-between gap-2">
                <p className="text-xs font-semibold text-ink-primary">
                  <span className="tabular-nums font-bold text-brand-primary">
                    {activeSession.options.length}
                  </span>{' '}
                  {formatMealSlotLabel(activeSession.mealSlot)}{' '}
                  {activeSession.options.length === 1 ? 'option' : 'options'} ready to cook
                </p>
              </div>

              <div className="flex flex-wrap items-center gap-2">
                <button
                  type="button"
                  disabled={discardMutation.isPending || generateMutation.isPending}
                  onClick={handleResumeSession}
                  className="inline-flex flex-1 items-center justify-center gap-1.5 rounded-md bg-brand-primary px-3 py-2 text-xs font-semibold text-ink-onBrand transition-colors hover:bg-brand-hover disabled:cursor-not-allowed disabled:opacity-60"
                >
                  <span>Resume Meal Options →</span>
                </button>

                <button
                  type="button"
                  disabled={discardMutation.isPending || generateMutation.isPending}
                  onClick={handleDiscardSession}
                  className="inline-flex items-center justify-center rounded-md border border-border-strong bg-surface px-3 py-2 text-xs font-medium text-ink-secondary transition-colors hover:text-ink-primary disabled:cursor-not-allowed disabled:opacity-60"
                >
                  {discardMutation.isPending ? 'Discarding...' : 'Discard'}
                </button>
              </div>
            </div>
          </div>
        )}

        {/* Meal Slot Selector Pills */}
        <div>
          <span className="text-xs font-semibold uppercase tracking-wide text-ink-muted">
            Meal Slot
          </span>
          <div
            role="group"
            aria-label="Select meal slot"
            className="mt-2 flex flex-wrap gap-1.5"
          >
            {MEAL_SLOT_OPTIONS.map((slot) => {
              const isSelected = selectedSlot === slot.value;
              return (
                <button
                  key={slot.value}
                  type="button"
                  aria-pressed={isSelected}
                  disabled={generateMutation.isPending}
                  onClick={() => setSelectedSlot(slot.value)}
                  className={`rounded-pill border px-3 py-1.5 text-xs font-semibold transition-colors disabled:cursor-not-allowed disabled:opacity-60 ${
                    isSelected
                      ? 'border-brand-primary bg-brand-primary text-ink-onBrand'
                      : 'border-border-subtle bg-surface-muted text-ink-secondary hover:border-border-strong hover:text-ink-primary'
                  }`}
                >
                  {slot.label}
                </button>
              );
            })}
          </div>
        </div>

        {/* Prioritize Expiring Toggle */}
        <div className="flex items-center justify-between gap-3 rounded-lg border border-border-subtle bg-surface-muted px-3 py-2.5">
          <div className="min-w-0">
            <div className="text-xs font-semibold text-ink-primary">Prioritize Expiring</div>
            <div className="text-xs text-ink-muted">
              {urgentExpiringCount > 0 ? (
                <span>
                  <span className="tabular-nums font-medium text-status-urgentText">
                    {urgentExpiringCount}
                  </span>{' '}
                  {urgentExpiringCount === 1 ? 'batch' : 'batches'} expiring within 48h
                </span>
              ) : (
                'Favor earliest-expiring stock first'
              )}
            </div>
          </div>

          <button
            type="button"
            role="switch"
            aria-checked={prioritizeExpiring}
            aria-label="Prioritize Expiring"
            disabled={generateMutation.isPending}
            onClick={() => onTogglePrioritizeExpiring(!prioritizeExpiring)}
            className={`inline-flex shrink-0 items-center gap-2 rounded-pill border px-3 py-1 text-xs font-semibold transition-colors disabled:cursor-not-allowed disabled:opacity-60 ${
              prioritizeExpiring
                ? 'border-status-urgentText bg-status-urgentText text-ink-onBrand'
                : 'border-border-strong bg-surface text-ink-secondary hover:text-ink-primary'
            }`}
          >
            <span
              aria-hidden="true"
              className={`inline-block h-2 w-2 rounded-full ${
                prioritizeExpiring ? 'bg-ink-onBrand' : 'bg-ink-muted'
              }`}
            />
            <span>{prioritizeExpiring ? 'On' : 'Off'}</span>
          </button>
        </div>

        {errorMessage &&
          (isRateLimited ? (
            <div
              role="alert"
              style={{
                backgroundColor: 'var(--status-soon-bg)',
                borderColor: 'var(--status-soon-accent)',
                color: 'var(--status-soon-text)',
              }}
              className="flex items-start gap-2 rounded-md border px-3 py-2.5 text-xs"
            >
              <Clock className="mt-0.5 h-3.5 w-3.5 shrink-0" />
              <div>
                <div className="font-semibold">
                  Daily cap reached for {selectedSlotLabel}
                </div>
                <p className="mt-0.5 opacity-90">{errorMessage}</p>
              </div>
            </div>
          ) : (
            <div
              role="alert"
              className="flex items-start gap-2 rounded-md border border-status-urgentBorder bg-status-urgentBg px-3 py-2 text-xs text-status-urgentText"
            >
              <AlertCircle className="mt-0.5 h-3.5 w-3.5 shrink-0" />
              <span>{errorMessage}</span>
            </div>
          ))}
      </div>

      <div className="mt-4">
        <button
          type="button"
          disabled={generateMutation.isPending}
          onClick={handleGenerate}
          className="inline-flex w-full items-center justify-center gap-2 rounded-md bg-brand-primary px-4 py-2.5 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover disabled:cursor-not-allowed disabled:opacity-75"
        >
          {generateMutation.isPending ? (
            <>
              <Loader2 className="h-4 w-4 animate-spin" />
              <span>Matching earliest-expiring stock...</span>
            </>
          ) : (
            <>
              <Sparkles className="h-4 w-4" />
              <span>What Can I Cook Now?</span>
            </>
          )}
        </button>
      </div>
    </section>
  );
}
