import { useEffect, useState, type FormEvent } from 'react';
import { useMutation, useQueryClient } from '@tanstack/react-query';
import { Scale } from 'lucide-react';
import {
  ApiError,
  apiClient,
  type WeightHistoryResponse,
} from '../../lib/api-client';
import { queryKeys } from '../../lib/query-keys';

interface WeightGoalCardProps {
  data?: WeightHistoryResponse;
  isLoading: boolean;
  isError: boolean;
}

const SVG_WIDTH = 320;
const SVG_HEIGHT = 88;
const PAD_X = 12;
const PAD_Y = 12;

interface SparklineGeometry {
  linePath: string;
  areaPath: string;
  points: Array<{ x: number; y: number; weightKg: number }>;
  targetY: number | null;
}

function buildSparklineGeometry(
  weights: number[],
  targetWeightKg: number | null,
): SparklineGeometry | null {
  if (weights.length === 0) {
    return null;
  }

  const allValues = targetWeightKg != null ? [...weights, targetWeightKg] : [...weights];
  let minVal = Math.min(...allValues);
  let maxVal = Math.max(...allValues);

  if (minVal === maxVal) {
    minVal -= 1;
    maxVal += 1;
  } else {
    const pad = (maxVal - minVal) * 0.12;
    minVal -= pad;
    maxVal += pad;
  }

  const innerWidth = SVG_WIDTH - PAD_X * 2;
  const innerHeight = SVG_HEIGHT - PAD_Y * 2;
  const toY = (val: number) =>
    PAD_Y + ((maxVal - val) / (maxVal - minVal)) * innerHeight;

  const plotWeights = weights.length === 1 ? [weights[0], weights[0]] : weights;
  const points = plotWeights.map((w, idx) => {
    const x =
      plotWeights.length > 1
        ? PAD_X + (idx / (plotWeights.length - 1)) * innerWidth
        : PAD_X + innerWidth / 2;
    return { x, y: toY(w), weightKg: w };
  });

  const linePath = points
    .map((pt, idx) => `${idx === 0 ? 'M' : 'L'} ${pt.x.toFixed(1)} ${pt.y.toFixed(1)}`)
    .join(' ');

  const baselineY = SVG_HEIGHT - PAD_Y;
  const firstPt = points[0];
  const lastPt = points[points.length - 1];
  const areaPath = `${linePath} L ${lastPt.x.toFixed(1)} ${baselineY.toFixed(1)} L ${firstPt.x.toFixed(1)} ${baselineY.toFixed(1)} Z`;

  const targetY = targetWeightKg != null ? toY(targetWeightKg) : null;

  return {
    linePath,
    areaPath,
    points: weights.length === 1 ? [points[1]] : points,
    targetY,
  };
}

function formatWeight(value: number | null | undefined): string {
  return value != null ? `${value.toFixed(1)} kg` : '—';
}

function formatDelta(value: number | null | undefined): string {
  if (value == null) return '—';
  const sign = value > 0 ? '+' : '';
  return `${sign}${value.toFixed(1)} kg`;
}

export function WeightGoalCard({ data, isLoading, isError }: WeightGoalCardProps) {
  const queryClient = useQueryClient();
  const [weightInput, setWeightInput] = useState('');
  const [recalculateMacros, setRecalculateMacros] = useState(true);
  const [validationError, setValidationError] = useState<string | null>(null);
  const [statusNote, setStatusNote] = useState<string | null>(null);

  useEffect(() => {
    if (data?.currentWeightKg != null) {
      setWeightInput(data.currentWeightKg.toFixed(1));
    }
  }, [data?.currentWeightKg]);

  const logMutation = useMutation({
    mutationFn: apiClient.weights.log,
    onSuccess: (response) => {
      setValidationError(null);
      setStatusNote(
        response.recalculated
          ? 'Weight logged & daily macros recalculated.'
          : 'Weight logged.',
      );
      void queryClient.invalidateQueries({ queryKey: queryKeys.dashboard.weights });
      void queryClient.invalidateQueries({ queryKey: queryKeys.dashboard.summary });
      void queryClient.invalidateQueries({ queryKey: queryKeys.dashboard.all });
      void queryClient.invalidateQueries({ queryKey: queryKeys.profile.me });
    },
    onError: (err) => {
      setStatusNote(null);
      if (err instanceof ApiError) {
        setValidationError(err.message || 'Unable to log weight.');
      } else {
        setValidationError('Unable to log weight. Please try again.');
      }
    },
  });

  const handleSubmit = (event: FormEvent<HTMLFormElement>) => {
    event.preventDefault();
    setStatusNote(null);

    const parsed = Number(weightInput);
    if (!Number.isFinite(parsed) || parsed < 25 || parsed > 350) {
      setValidationError('Enter a valid weight between 25.0 and 350.0 kg.');
      return;
    }

    setValidationError(null);
    logMutation.mutate({
      weightKg: Number(parsed.toFixed(1)),
      recalculateMacros,
    });
  };

  if (isLoading) {
    return (
      <section className="flex h-full flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div className="space-y-4">
          <div className="h-5 w-40 animate-pulse rounded-sm bg-surface-subtle" />
          <div className="h-24 w-full animate-pulse rounded-lg bg-surface-subtle" />
          <div className="grid grid-cols-4 gap-2">
            <div className="h-12 animate-pulse rounded-md bg-surface-subtle" />
            <div className="h-12 animate-pulse rounded-md bg-surface-subtle" />
            <div className="h-12 animate-pulse rounded-md bg-surface-subtle" />
            <div className="h-12 animate-pulse rounded-md bg-surface-subtle" />
          </div>
          <div className="h-10 w-full animate-pulse rounded-md bg-surface-subtle" />
        </div>
      </section>
    );
  }

  if (isError || !data) {
    return (
      <section className="flex h-full flex-col justify-between rounded-xl border border-status-urgentBorder bg-status-urgentBg p-card shadow-card">
        <div>
          <h2 className="text-base font-semibold text-status-urgentText">Weight Trend &amp; Goal</h2>
          <p className="mt-2 text-sm text-status-urgentText">
            Unable to load weight history right now. Please refresh or try again.
          </p>
        </div>
      </section>
    );
  }

  const sortedEntries = [...data.entries].sort(
    (a, b) => new Date(a.loggedAt).getTime() - new Date(b.loggedAt).getTime(),
  );
  const entryWeights = sortedEntries.map((entry) => entry.weightKg);
  const sparklineWeights =
    entryWeights.length > 0
      ? entryWeights
      : data.startWeightKg != null && data.currentWeightKg != null
        ? [data.startWeightKg, data.currentWeightKg]
        : data.currentWeightKg != null
          ? [data.currentWeightKg]
          : [];

  const geometry = buildSparklineGeometry(sparklineWeights, data.targetWeightKg);

  return (
    <section className="flex h-full flex-col justify-between rounded-xl border border-border-subtle bg-surface p-card shadow-card">
      <div>
        <div className="flex items-center justify-between gap-2">
          <div className="flex items-center gap-2">
            <Scale className="h-4 w-4 text-brand-primary" />
            <h2 className="text-base font-semibold text-ink-primary">Weight Trend &amp; Goal</h2>
          </div>
          {data.entries.length > 0 && (
            <span className="tabular-nums text-xs text-ink-muted">
              {data.entries.length} {data.entries.length === 1 ? 'entry' : 'entries'}
            </span>
          )}
        </div>

        {/* SVG Sparkline */}
        <div className="mt-3 rounded-lg border border-border-subtle bg-surface-muted p-3">
          {geometry ? (
            <svg
              viewBox={`0 0 ${SVG_WIDTH} ${SVG_HEIGHT}`}
              className="h-24 w-full overflow-visible"
              role="img"
              aria-label={`Weight trend from ${formatWeight(data.startWeightKg)} to ${formatWeight(data.currentWeightKg)} with target ${formatWeight(data.targetWeightKg)}`}
            >
              {geometry.targetY != null && (
                <g>
                  <line
                    x1={PAD_X}
                    y1={geometry.targetY}
                    x2={SVG_WIDTH - PAD_X}
                    y2={geometry.targetY}
                    stroke="var(--border-strong)"
                    strokeWidth="1.5"
                    strokeDasharray="4 4"
                  />
                  <text
                    x={SVG_WIDTH - PAD_X}
                    y={Math.max(10, geometry.targetY - 4)}
                    textAnchor="end"
                    fill="var(--text-muted)"
                    fontSize="10"
                    className="tabular-nums"
                  >
                    Target {data.targetWeightKg?.toFixed(1)}kg
                  </text>
                </g>
              )}

              <path d={geometry.areaPath} fill="var(--chart-weight-fill)" />
              <path
                d={geometry.linePath}
                fill="none"
                stroke="var(--chart-weight-line)"
                strokeWidth="2.5"
                strokeLinecap="round"
                strokeLinejoin="round"
              />

              {geometry.points.map((pt, idx) => {
                const isLast = idx === geometry.points.length - 1;
                return (
                  <circle
                    key={`${pt.x}-${pt.y}-${idx}`}
                    cx={pt.x}
                    cy={pt.y}
                    r={isLast ? 4 : 2.75}
                    fill={isLast ? 'var(--chart-weight-line)' : 'var(--bg-surface)'}
                    stroke="var(--chart-weight-line)"
                    strokeWidth="2"
                  />
                );
              })}
            </svg>
          ) : (
            <div className="flex h-24 items-center justify-center text-xs text-ink-muted">
              Log your first weight to visualize your trend toward goal.
            </div>
          )}
        </div>

        {/* Stat Badges */}
        <div className="mt-3 grid grid-cols-2 gap-2 sm:grid-cols-4">
          <div className="rounded-md border border-border-subtle bg-surface-muted px-2.5 py-2">
            <div className="text-xs text-ink-muted">Start</div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-ink-primary">
              {formatWeight(data.startWeightKg)}
            </div>
          </div>
          <div className="rounded-md border border-border-subtle bg-surface-muted px-2.5 py-2">
            <div className="text-xs text-ink-muted">Current</div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-brand-primary">
              {formatWeight(data.currentWeightKg)}
            </div>
          </div>
          <div className="rounded-md border border-border-subtle bg-surface-muted px-2.5 py-2">
            <div className="text-xs text-ink-muted">Target</div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-ink-primary">
              {formatWeight(data.targetWeightKg)}
            </div>
          </div>
          <div className="rounded-md border border-border-subtle bg-surface-muted px-2.5 py-2">
            <div className="text-xs text-ink-muted">Delta</div>
            <div className="tabular-nums mt-0.5 text-sm font-semibold text-ink-primary">
              {formatDelta(data.deltaKg)}
            </div>
          </div>
        </div>
      </div>

      {/* Inline Log Weight Form */}
      <form onSubmit={handleSubmit} className="mt-4 space-y-2.5 border-t border-border-subtle pt-3.5">
        <div className="flex flex-col gap-2 sm:flex-row sm:items-end">
          <div className="flex-1">
            <label
              htmlFor="log-current-weight"
              className="block text-xs font-medium text-ink-secondary"
            >
              Log Current Weight (kg)
            </label>
            <input
              id="log-current-weight"
              type="number"
              step="0.1"
              min="25"
              max="350"
              value={weightInput}
              onChange={(e) => setWeightInput(e.target.value)}
              placeholder="e.g. 74.5"
              className="tabular-nums mt-1 w-full rounded-md border border-border-subtle bg-surface px-3 py-2 text-sm text-ink-primary placeholder:text-ink-muted focus:border-border-focus focus:outline-none"
            />
          </div>
          <button
            type="submit"
            disabled={logMutation.isPending}
            className="shrink-0 rounded-md bg-brand-primary px-4 py-2 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover disabled:cursor-not-allowed disabled:opacity-60"
          >
            {logMutation.isPending ? 'Logging…' : 'Log Weight'}
          </button>
        </div>

        <label className="flex cursor-pointer items-center gap-2 text-xs text-ink-secondary">
          <input
            type="checkbox"
            checked={recalculateMacros}
            onChange={(e) => setRecalculateMacros(e.target.checked)}
            className="h-4 w-4 rounded border-border-strong accent-brand-primary"
          />
          <span>Recalculate daily calories for new weight</span>
        </label>

        {validationError && (
          <p role="alert" className="text-xs font-medium text-status-urgentText">
            {validationError}
          </p>
        )}
        {statusNote && !validationError && (
          <p role="status" className="text-xs font-medium text-status-freshText">
            {statusNote}
          </p>
        )}
      </form>
    </section>
  );
}
