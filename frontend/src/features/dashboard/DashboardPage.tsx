import { useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { apiClient } from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';
import { UnifiedKitchenInventoryCard } from '../inventory/UnifiedKitchenInventoryCard';
import { UrgentExpiryAlertBar } from '../inventory/UrgentExpiryAlertBar';
import { MealGeneratorHeroCard } from '../meal-builder/MealGeneratorHeroCard';
import { MacroSummaryCard } from './MacroSummaryCard';
import { WeightGoalCard } from './WeightGoalCard';

export function DashboardPage() {
  const [prioritizeExpiring, setPrioritizeExpiring] = useState(false);

  const summaryQuery = useQuery({
    queryKey: queryKeys.dashboard.summary,
    queryFn: apiClient.dashboard.getSummary,
  });

  const weightsQuery = useQuery({
    queryKey: queryKeys.dashboard.weights,
    queryFn: apiClient.weights.getHistory,
  });

  const inventoryQuery = useQuery({
    queryKey: queryKeys.inventory.all,
    queryFn: apiClient.inventory.getAll,
  });

  const urgentBatches = inventoryQuery.data?.urgentExpiringBatches ?? [];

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

      {/* Urgent Expiry Alert Bar (<= 48h) */}
      <UrgentExpiryAlertBar
        urgentBatches={urgentBatches}
        prioritizeInNextMeal={prioritizeExpiring}
        onTogglePrioritize={setPrioritizeExpiring}
      />

      {/* Kitchen Inventory & Meal Generator */}
      <div className="grid grid-cols-1 gap-4 lg:grid-cols-12">
        <div className="lg:col-span-7">
          <UnifiedKitchenInventoryCard />
        </div>

        <div className="lg:col-span-5">
          <MealGeneratorHeroCard
            prioritizeExpiring={prioritizeExpiring}
            onTogglePrioritizeExpiring={setPrioritizeExpiring}
            urgentExpiringCount={urgentBatches.length}
          />
        </div>
      </div>
    </div>
  );
}
