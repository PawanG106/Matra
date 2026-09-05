import { Flame } from 'lucide-react';
import { Link } from 'react-router-dom';
import type { DashboardSummaryResponse } from '../../lib/api-client';

interface MacroSummaryCardProps {
  data?: DashboardSummaryResponse;
  isLoading: boolean;
  isError: boolean;
}

interface MacroBarConfig {
  key: 'proteinG' | 'carbsG' | 'fatsG';
  label: string;
  barClass: string;
  trackClass: string;
  textClass: string;
}

const MACRO_BARS: MacroBarConfig[] = [
  {
    key: 'proteinG',
    label: 'Protein',
    barClass: 'bg-macro-protein',
    trackClass: 'bg-macro-proteinTrack',
    textClass: 'text-macro-protein',
  },
  {
    key: 'carbsG',
    label: 'Carbs',
    barClass: 'bg-macro-carbs',
    trackClass: 'bg-macro-carbsTrack',
    textClass: 'text-macro-carbs',
  },
  {
    key: 'fatsG',
    label: 'Fats',
    barClass: 'bg-macro-fats',
    trackClass: 'bg-macro-fatsTrack',
    textClass: 'text-macro-fats',
  },
];

export function MacroSummaryCard({ data, isLoading, isError }: MacroSummaryCardProps) {
  if (isLoading) {
    return (
      <section className="flex h-full flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div className="space-y-4">
          <div className="h-5 w-44 animate-pulse rounded-sm bg-surface-subtle" />
          <div className="h-12 w-36 animate-pulse rounded-md bg-surface-subtle" />
          <div className="space-y-3 pt-2">
            <div className="h-8 w-full animate-pulse rounded-md bg-surface-subtle" />
            <div className="h-8 w-full animate-pulse rounded-md bg-surface-subtle" />
            <div className="h-8 w-full animate-pulse rounded-md bg-surface-subtle" />
          </div>
        </div>
      </section>
    );
  }

  if (isError || !data) {
    return (
      <section className="flex h-full flex-col justify-between rounded-xl border border-status-urgentBorder bg-status-urgentBg p-card shadow-card">
        <div>
          <h2 className="text-base font-semibold text-status-urgentText">Daily Macro Budget</h2>
          <p className="mt-2 text-sm text-status-urgentText">
            Unable to load today&apos;s macro summary right now. Please refresh or try again.
          </p>
        </div>
      </section>
    );
  }

  if (!data.profileCompleted) {
    return (
      <section className="flex h-full flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div>
          <div className="flex items-center justify-between gap-2">
            <h2 className="text-base font-semibold text-ink-primary">Remaining Daily Macros</h2>
            <span className="rounded-pill bg-surface-chip px-2.5 py-0.5 text-xs font-medium text-ink-muted">
              Setup required
            </span>
          </div>
          <p className="mt-3 text-sm text-ink-secondary">
            Complete your biometrics and weight goal to unlock your daily calorie and macro targets.
          </p>
        </div>
        <div className="mt-5">
          <Link
            to="/profile"
            className="inline-flex items-center rounded-md bg-brand-primary px-4 py-2 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover"
          >
            Complete Profile Setup
          </Link>
        </div>
      </section>
    );
  }

  const targetCalories = data.target.calories;
  const consumedCalories = data.consumed.calories;
  const remainingCalories = data.remaining.calories;
  const overflowCalories = data.overflow.calories;
  const calorieProgressPct =
    targetCalories > 0 ? Math.min(100, Math.round((consumedCalories / targetCalories) * 100)) : 0;

  return (
    <section className="flex h-full flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card">
      <div>
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Flame className="h-4 w-4 text-brand-accent" />
            <h2 className="text-base font-semibold text-ink-primary">Remaining Daily Macros</h2>
          </div>
          <span className="tabular-nums text-xs font-medium text-ink-muted">{data.date}</span>
        </div>

        {/* Hero Calories Readout */}
        <div className="mt-4 flex flex-wrap items-end justify-between gap-3 rounded-lg border border-border-subtle bg-surface-muted p-4">
          <div>
            <div className="text-xs font-medium uppercase tracking-wide text-ink-muted">
              Calories Remaining
            </div>
            <div className="mt-1 flex items-baseline gap-2">
              <span className="tabular-nums text-3xl font-bold tracking-tight text-macro-calories sm:text-4xl">
                {remainingCalories.toLocaleString()}
              </span>
              <span className="text-sm font-medium text-ink-secondary">kcal left</span>
            </div>
          </div>

          <div className="flex flex-col items-start gap-1.5 sm:items-end">
            {data.isOverCalories && (
              <span
                role="status"
                className="tabular-nums inline-flex items-center rounded-pill border border-status-urgentBorder bg-status-urgentBadge px-2.5 py-0.5 text-xs font-semibold text-status-urgentText"
              >
                +{overflowCalories.toLocaleString()} kcal over
              </span>
            )}
            <div className="tabular-nums text-xs text-ink-secondary">
              <span className="font-semibold text-ink-primary">
                {consumedCalories.toLocaleString()}
              </span>{' '}
              consumed /{' '}
              <span className="font-semibold text-ink-primary">
                {targetCalories.toLocaleString()}
              </span>{' '}
              kcal target
            </div>
          </div>
        </div>

        {/* Calories subtle bar */}
        <div className="mt-3">
          <div
            role="progressbar"
            aria-label="Daily calories consumed"
            aria-valuenow={consumedCalories}
            aria-valuemin={0}
            aria-valuemax={targetCalories}
            className="h-2 w-full overflow-hidden rounded-pill bg-macro-caloriesTrack"
          >
            <div
              className={`h-full rounded-pill transition-all duration-300 ${
                data.isOverCalories ? 'bg-status-urgentText' : 'bg-macro-calories'
              }`}
              style={{ width: `${calorieProgressPct}%` }}
            />
          </div>
        </div>
      </div>

      {/* Macro Progress Bars */}
      <div className="mt-5 space-y-3.5">
        {MACRO_BARS.map((macro) => {
          const targetVal = data.target[macro.key];
          const consumedVal = data.consumed[macro.key];
          const remainingVal = data.remaining[macro.key];
          const overflowVal = data.overflow[macro.key];
          const pct =
            targetVal > 0 ? Math.min(100, Math.round((consumedVal / targetVal) * 100)) : 0;

          return (
            <div key={macro.key} className="space-y-1.5">
              <div className="flex items-baseline justify-between gap-2 text-sm">
                <div className="flex items-center gap-2">
                  <span className={`font-semibold ${macro.textClass}`}>{macro.label}</span>
                  {overflowVal > 0 && (
                    <span className="tabular-nums rounded-pill bg-status-urgentBg px-2 py-0.5 text-xs font-medium text-status-urgentText">
                      +{overflowVal}g over
                    </span>
                  )}
                </div>
                <div className="tabular-nums text-xs text-ink-secondary">
                  <span className="font-semibold text-ink-primary">{remainingVal}g</span> left /{' '}
                  <span>{targetVal}g</span>
                </div>
              </div>
              <div
                role="progressbar"
                aria-label={`${macro.label} intake`}
                aria-valuenow={consumedVal}
                aria-valuemin={0}
                aria-valuemax={targetVal}
                className={`h-2.5 w-full overflow-hidden rounded-pill ${macro.trackClass}`}
              >
                <div
                  className={`h-full rounded-pill transition-all duration-300 ${macro.barClass}`}
                  style={{ width: `${pct}%` }}
                />
              </div>
            </div>
          );
        })}
      </div>
    </section>
  );
}
