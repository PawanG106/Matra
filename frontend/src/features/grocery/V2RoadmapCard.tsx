import { Zap } from 'lucide-react';

const DEFAULT_V2_PLATFORMS = ['Blinkit', 'Zepto', 'Amazon Now', 'Instamart'];

export interface V2RoadmapCardProps {
  platforms?: string[];
}

export function V2RoadmapCard({ platforms }: V2RoadmapCardProps) {
  const resolvedPlatforms =
    platforms && platforms.length > 0 ? platforms : DEFAULT_V2_PLATFORMS;

  return (
    <aside
      aria-label="Quick-commerce V2 roadmap"
      className="rounded-xl border border-border-subtle bg-surface-muted/80 p-card shadow-card"
    >
      <div className="flex flex-col gap-3 sm:flex-row sm:items-center sm:justify-between">
        <div className="flex items-start gap-2.5">
          <div className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-md bg-brand-accentTint text-brand-accentText">
            <Zap className="h-4 w-4" />
          </div>
          <div>
            <div className="flex flex-wrap items-center gap-2">
              <h2 className="text-sm font-semibold text-ink-primary">
                Quick-Commerce Cart Sync
              </h2>
              <span className="rounded-pill border border-border-strong bg-surface px-2 py-0.5 text-[11px] font-semibold text-ink-secondary">
                V2 Roadmap · Coming Soon
              </span>
            </div>
            <p className="mt-0.5 text-xs text-ink-muted">
              One-tap cart export with automatic gram-to-pack matching is planned for V2.
            </p>
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-1.5">
          {resolvedPlatforms.map((platform) => (
            <span
              key={platform}
              className="rounded-pill border border-border-subtle bg-surface px-2.5 py-1 text-xs font-medium text-ink-secondary"
            >
              {platform}
            </span>
          ))}
        </div>
      </div>
    </aside>
  );
}
