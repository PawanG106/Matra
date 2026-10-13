import {
  AlertTriangle,
  Archive,
  Check,
  Loader2,
  PackageMinus,
  Refrigerator,
  Snowflake,
  Sparkles,
  Trash2,
  Utensils,
} from 'lucide-react';
import type {
  DietaryPreference,
  GroceryItemDto,
  GrocerySource,
  GroupedGroceryResponse,
  StorageLocation,
} from '../../lib/api-client';

interface CategoryConfig {
  key: keyof Pick<
    GroupedGroceryResponse,
    'depleted' | 'discarded' | 'macroGapSuggestion' | 'manualBasic'
  >;
  source: GrocerySource;
  title: string;
  description: string;
  emptyLabel: string;
  icon: typeof PackageMinus;
  badgeClass: string;
  iconContainerClass: string;
}

const CATEGORY_SECTIONS: CategoryConfig[] = [
  {
    key: 'depleted',
    source: 'DEPLETED',
    title: 'Depleted from Cooking',
    description: 'Ingredients that hit 0g after logging meals.',
    emptyLabel: 'No depleted ingredients right now.',
    icon: PackageMinus,
    badgeClass: 'border-brand-border/40 bg-brand-tint text-brand-primary',
    iconContainerClass: 'bg-brand-tint text-brand-primary',
  },
  {
    key: 'discarded',
    source: 'DISCARDED',
    title: 'Spoiled / Discarded',
    description: 'Perishables discarded from your kitchen inventory.',
    emptyLabel: 'No discarded items to replace.',
    icon: AlertTriangle,
    badgeClass: 'border-status-urgentBorder bg-status-urgentBg text-status-urgentText',
    iconContainerClass: 'bg-status-urgentBg text-status-urgentText',
  },
  {
    key: 'macroGapSuggestion',
    source: 'MACRO_GAP_SUGGESTION',
    title: 'Dietary-Matched Protein Restocks',
    description: 'High-protein staples queued to close macro shortfalls.',
    emptyLabel: 'No macro-gap protein restocks queued.',
    icon: Sparkles,
    badgeClass: 'border-status-soonAccent/40 bg-status-soonBg text-status-soonText',
    iconContainerClass: 'bg-status-soonBg text-status-soonText',
  },
  {
    key: 'manualBasic',
    source: 'MANUAL_BASIC',
    title: 'Kitchen Basics & Manual',
    description: 'Essential spices, cooking fats, and custom items.',
    emptyLabel: 'No manual items or kitchen basics added yet.',
    icon: Utensils,
    badgeClass: 'border-border-subtle bg-surface-muted text-ink-secondary',
    iconContainerClass: 'bg-surface-muted text-ink-secondary',
  },
];

function formatGrams(grams: number): string {
  if (Number.isInteger(grams)) {
    return `${grams}g`;
  }
  return `${Number(grams.toFixed(1))}g`;
}

function formatDietaryTag(tag: DietaryPreference): string {
  switch (tag) {
    case 'NON_VEG':
      return 'Non-Veg';
    case 'VEG':
      return 'Veg';
    case 'VEGAN':
      return 'Vegan';
  }
}

const STORAGE_ZONE_META: Record<
  StorageLocation,
  { label: string; icon: typeof Refrigerator; pillClass: string }
> = {
  FRIDGE: {
    label: 'Fridge',
    icon: Refrigerator,
    pillClass: 'border-brand-border/40 bg-brand-tint text-brand-primary',
  },
  FREEZER: {
    label: 'Freezer',
    icon: Snowflake,
    pillClass: 'border-border-strong bg-surface-muted text-ink-secondary',
  },
  PANTRY: {
    label: 'Pantry',
    icon: Archive,
    pillClass: 'border-status-soonAccent/40 bg-status-soonBg text-status-soonText',
  },
};

export interface CategorizedGroceryListProps {
  grouped: GroupedGroceryResponse;
  togglingId: string | null;
  removingId: string | null;
  onToggle: (id: string) => void;
  onRemove: (id: string) => void;
}

export function CategorizedGroceryList({
  grouped,
  togglingId,
  removingId,
  onToggle,
  onRemove,
}: CategorizedGroceryListProps) {
  return (
    <div className="grid grid-cols-1 gap-4 lg:grid-cols-2">
      {CATEGORY_SECTIONS.map((section) => {
        const Icon = section.icon;
        const rawItems = grouped[section.key] ?? [];
        const sortedItems = [...rawItems].sort((a, b) => {
          if (a.isPurchased === b.isPurchased) return 0;
          return a.isPurchased ? 1 : -1;
        });
        const remainingCount = rawItems.filter((item) => !item.isPurchased).length;

        return (
          <section
            key={section.source}
            aria-label={section.title}
            className="flex flex-col rounded-xl border border-border-subtle bg-surface p-card shadow-card"
          >
            <div className="flex items-start justify-between gap-3 border-b border-border-subtle pb-3">
              <div className="flex items-start gap-2.5">
                <div
                  className={`mt-0.5 flex h-8 w-8 shrink-0 items-center justify-center rounded-md ${section.iconContainerClass}`}
                >
                  <Icon className="h-4 w-4" />
                </div>
                <div>
                  <h2 className="text-base font-semibold text-ink-primary">{section.title}</h2>
                  <p className="text-xs text-ink-muted">{section.description}</p>
                </div>
              </div>

              <span
                className={`tabular-nums shrink-0 rounded-pill border px-2.5 py-0.5 text-xs font-semibold ${section.badgeClass}`}
              >
                {remainingCount}/{rawItems.length}
              </span>
            </div>

            {sortedItems.length === 0 ? (
              <div className="flex flex-1 items-center justify-center py-8 text-center text-xs text-ink-muted">
                {section.emptyLabel}
              </div>
            ) : (
              <ul className="mt-3 space-y-2">
                {sortedItems.map((item: GroceryItemDto) => {
                  const isToggling = togglingId === item.id;
                  const isRemoving = removingId === item.id;
                  const isBusy = isToggling || isRemoving;
                  const storageZone = item.stockedLocation ?? item.defaultStorageLocation ?? null;
                  const zoneMeta = storageZone ? STORAGE_ZONE_META[storageZone] : null;
                  const ZoneIcon = zoneMeta?.icon;

                  return (
                    <li
                      key={item.id}
                      className={`flex items-center justify-between gap-3 rounded-lg border px-3 py-2.5 transition-colors ${
                        item.isPurchased
                          ? 'border-border-subtle bg-surface-muted/70'
                          : 'border-border-subtle bg-surface-elevated hover:border-border-strong'
                      }`}
                    >
                      <div className="flex min-w-0 flex-1 items-center gap-3">
                        <button
                          type="button"
                          role="checkbox"
                          aria-checked={item.isPurchased}
                          aria-label={`Mark ${item.itemName} as ${
                            item.isPurchased ? 'unpurchased' : 'purchased'
                          }`}
                          disabled={isBusy}
                          onClick={() => onToggle(item.id)}
                          className={`flex h-5 w-5 shrink-0 items-center justify-center rounded-sm border transition-colors ${
                            item.isPurchased
                              ? 'border-brand-primary bg-brand-primary text-ink-onBrand'
                              : 'border-border-strong bg-surface hover:border-brand-border'
                          } disabled:opacity-60`}
                        >
                          {isToggling ? (
                            <Loader2 className="h-3 w-3 animate-spin" />
                          ) : item.isPurchased ? (
                            <Check className="h-3.5 w-3.5" />
                          ) : null}
                        </button>

                        <div className="min-w-0 flex-1">
                          <div
                            className={`truncate text-sm font-medium ${
                              item.isPurchased
                                ? 'text-ink-muted line-through'
                                : 'text-ink-primary'
                            }`}
                            title={item.itemName}
                          >
                            {item.itemName}
                          </div>
                        </div>
                      </div>

                      <div className="flex shrink-0 items-center gap-2">
                        {item.suggestedGrams !== null && item.suggestedGrams > 0 && (
                          <span
                            className={`tabular-nums rounded-pill border px-2 py-0.5 text-xs font-semibold ${
                              item.isPurchased
                                ? 'border-border-subtle bg-surface-chip text-ink-muted line-through'
                                : 'border-status-freshBorder bg-status-freshBg text-status-freshText'
                            }`}
                          >
                            {formatGrams(item.suggestedGrams)}
                          </span>
                        )}

                        {zoneMeta && ZoneIcon && (
                          <span
                            className={`inline-flex items-center gap-1 rounded-pill border px-2 py-0.5 text-[11px] font-medium ${
                              item.isPurchased
                                ? 'border-border-subtle bg-surface-chip text-ink-muted'
                                : zoneMeta.pillClass
                            }`}
                          >
                            <ZoneIcon className="h-3 w-3 shrink-0" />
                            <span>{zoneMeta.label}</span>
                          </span>
                        )}

                        {section.source !== 'MANUAL_BASIC' && item.dietaryTag && (
                          <span className="rounded-pill border border-border-subtle bg-surface-chip px-2 py-0.5 text-[11px] font-medium text-ink-secondary">
                            {formatDietaryTag(item.dietaryTag)}
                          </span>
                        )}

                        <button
                          type="button"
                          onClick={() => onRemove(item.id)}
                          disabled={isBusy}
                          aria-label={`Remove ${item.itemName}`}
                          className="rounded-md p-1.5 text-ink-muted transition-colors hover:bg-status-urgentBg hover:text-status-urgentText disabled:opacity-60"
                        >
                          {isRemoving ? (
                            <Loader2 className="h-4 w-4 animate-spin" />
                          ) : (
                            <Trash2 className="h-4 w-4" />
                          )}
                        </button>
                      </div>
                    </li>
                  );
                })}
              </ul>
            )}
          </section>
        );
      })}
    </div>
  );
}
