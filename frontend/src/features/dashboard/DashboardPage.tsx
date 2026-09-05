import { useQuery } from '@tanstack/react-query';
import { ChefHat, Refrigerator, Sparkles } from 'lucide-react';
import { Link } from 'react-router-dom';
import { apiClient } from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import { MacroSummaryCard } from './MacroSummaryCard';
import { WeightGoalCard } from './WeightGoalCard';

export function DashboardPage() {
  const summaryQuery = useQuery({
    queryKey: queryKeys.dashboard.summary,
    queryFn: apiClient.dashboard.getSummary,
  });

  const weightsQuery = useQuery({
    queryKey: queryKeys.dashboard.weights,
    queryFn: apiClient.weights.getHistory,
  });

  return (
    <div className="space-y-4">
      {/* Top Summary Strip: ~62% Macro Summary / ~38% Weight Sparkline */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div className="lg:col-span-7">
          <MacroSummaryCard
            data={summaryQuery.data}
            isLoading={summaryQuery.isLoading}
            isError={summaryQuery.isError}
          />
        </div>
        <div className="lg:col-span-5">
          <WeightGoalCard
            data={weightsQuery.data}
            isLoading={weightsQuery.isLoading}
            isError={weightsQuery.isError}
          />
        </div>
      </div>

      {/* Upcoming Epic 2 & Epic 3 Slices */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <section className="flex flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card lg:col-span-7">
          <div>
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <Refrigerator className="h-4 w-4 text-brand-primary" />
                <h2 className="text-base font-semibold text-ink-primary">Kitchen Inventory</h2>
              </div>
              <span className="rounded-pill bg-surface-chip px-2.5 py-0.5 text-xs font-medium text-ink-muted">
                Coming in Epic 2
              </span>
            </div>
            <p className="mt-2 text-sm text-ink-secondary">
              Track fridge and pantry staples with expiry urgency badges so perishable ingredients
              are prioritized first.
            </p>
          </div>
          <div className="mt-4">
            <Link
              to="/inventory"
              className="inline-flex items-center rounded-md border border-border-subtle bg-surface-muted px-3.5 py-2 text-sm font-medium text-ink-primary transition-colors hover:bg-surface-subtle"
            >
              Open Kitchen Inventory
            </Link>
          </div>
        </section>

        <section className="flex flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card lg:col-span-5">
          <div>
            <div className="flex items-center justify-between gap-2">
              <div className="flex items-center gap-2">
                <ChefHat className="h-4 w-4 text-brand-accent" />
                <h2 className="text-base font-semibold text-ink-primary">Meal Generator</h2>
              </div>
              <span className="rounded-pill bg-brand-accentTint px-2.5 py-0.5 text-xs font-medium text-brand-accentText">
                Coming in Epic 3
              </span>
            </div>
            <p className="mt-2 text-sm text-ink-secondary">
              Generate macro-fitted recipes from your fridge inventory that respect your dietary
              lock.
            </p>
          </div>
          <div className="mt-4">
            <button
              type="button"
              disabled
              className="inline-flex w-full items-center justify-center gap-2 rounded-md bg-brand-primary px-4 py-2.5 text-sm font-medium text-ink-onBrand opacity-75 transition-colors"
            >
              <Sparkles className="h-4 w-4" />
              <span>What Can I Cook Now?</span>
            </button>
          </div>
        </section>
      </div>
    </div>
  );
}
