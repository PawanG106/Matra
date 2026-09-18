import { useState } from 'react';
import { AlertTriangle, Sparkles } from 'lucide-react';
import type { InventoryBatchDto } from '../../lib/api-client';

export interface UrgentExpiryAlertBarProps {
  urgentBatches: InventoryBatchDto[];
  prioritizeInNextMeal?: boolean;
  onTogglePrioritize?: (nextValue: boolean) => void;
}

function formatUrgentExpiryLabel(daysUntilExpiry: number): string {
  if (daysUntilExpiry < 0) {
    return 'Expired';
  }
  if (daysUntilExpiry === 0) {
    return 'Expires today';
  }
  if (daysUntilExpiry === 1) {
    return 'Expires tomorrow';
  }
  return `Expires in ${daysUntilExpiry}d`;
}

export function UrgentExpiryAlertBar({
  urgentBatches,
  prioritizeInNextMeal,
  onTogglePrioritize,
}: UrgentExpiryAlertBarProps) {
  const [internalPrioritize, setInternalPrioritize] = useState(false);

  if (urgentBatches.length === 0) {
    return null;
  }

  const isPrioritized = prioritizeInNextMeal ?? internalPrioritize;

  const handleToggle = () => {
    const nextValue = !isPrioritized;
    if (prioritizeInNextMeal === undefined) {
      setInternalPrioritize(nextValue);
    }
    onTogglePrioritize?.(nextValue);
  };

  return (
    <section
      role="region"
      aria-label="Urgent expiring inventory"
      className="rounded-xl border border-status-urgentBorder bg-status-urgentBg px-4 py-3 text-status-urgentText shadow-card"
    >
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex min-w-0 flex-col gap-2">
          <div className="flex items-center gap-2">
            <AlertTriangle className="h-4 w-4 shrink-0 text-status-urgentText" />
            <span className="text-xs font-semibold uppercase tracking-wide text-status-urgentText">
              Use within 48 hours
            </span>
            <span className="tabular-nums rounded-pill bg-status-urgentBadge px-2 py-0.5 text-[11px] font-semibold text-status-urgentText">
              {urgentBatches.length}
            </span>
          </div>

          <ul className="flex flex-wrap items-center gap-1.5">
            {urgentBatches.map((batch) => (
              <li
                key={batch.batchId}
                className="tabular-nums inline-flex items-center gap-1 rounded-pill border border-status-urgentBorder bg-status-urgentBadge px-2.5 py-0.5 text-xs font-medium text-status-urgentText"
              >
                <span className="font-semibold">{batch.canonicalName}</span>
                <span className="tabular-nums">
                  ({batch.remainingGrams.toLocaleString()}g •{' '}
                  {formatUrgentExpiryLabel(batch.daysUntilExpiry)})
                </span>
              </li>
            ))}
          </ul>
        </div>

        <button
          type="button"
          aria-pressed={isPrioritized}
          onClick={handleToggle}
          className={`inline-flex shrink-0 items-center gap-2 self-start rounded-pill border px-3 py-1.5 text-xs font-semibold transition-colors sm:self-center ${
            isPrioritized
              ? 'border-status-urgentText bg-status-urgentText text-ink-onBrand'
              : 'border-status-urgentBorder bg-surface text-status-urgentText hover:bg-status-urgentBadge'
          }`}
        >
          <Sparkles className="h-3.5 w-3.5 shrink-0" />
          <span>Prioritize in Next Meal</span>
          <span
            aria-hidden="true"
            className={`inline-block h-2 w-2 rounded-full ${
              isPrioritized ? 'bg-ink-onBrand' : 'bg-status-urgentBorder'
            }`}
          />
        </button>
      </div>
    </section>
  );
}
