import { useState, type ReactNode } from 'react';
import {
  ChefHat,
  History,
  LayoutDashboard,
  Menu,
  Refrigerator,
  ShoppingCart,
  User,
  X,
} from 'lucide-react';

export type NavRoute = 'dashboard' | 'inventory' | 'history' | 'grocery' | 'profile';

interface AppShellProps {
  activeRoute: NavRoute;
  onNavigate: (route: NavRoute) => void;
  dietaryPreference?: 'VEG' | 'NON_VEG' | 'VEGAN';
  children: ReactNode;
}

const NAV_ITEMS: Array<{ id: NavRoute; label: string; icon: typeof LayoutDashboard }> = [
  { id: 'dashboard', label: 'Dashboard', icon: LayoutDashboard },
  { id: 'inventory', label: 'Kitchen Inventory', icon: Refrigerator },
  { id: 'history', label: 'Meal History', icon: History },
  { id: 'grocery', label: 'Smart Grocery List', icon: ShoppingCart },
  { id: 'profile', label: 'Profile & Goals', icon: User },
];

export function AppShell({
  activeRoute,
  onNavigate,
  dietaryPreference = 'VEG',
  children,
}: AppShellProps) {
  const [mobileOpen, setMobileOpen] = useState(false);

  const sidebarContent = (
    <div className="flex h-full flex-col justify-between bg-surface border-r border-border-subtle p-4">
      <div>
        <div className="flex items-center justify-between px-2 pb-6 pt-1">
          <div className="flex items-center gap-2.5">
            <div className="flex h-9 w-9 items-center justify-center rounded-md bg-brand-primary text-ink-onBrand">
              <ChefHat className="h-5 w-5" />
            </div>
            <div>
              <div className="text-lg font-semibold tracking-tight text-ink-primary">Matra</div>
              <div className="text-xs text-ink-muted">Fridge-to-Macros</div>
            </div>
          </div>
          <button
            type="button"
            className="rounded-md p-1.5 text-ink-secondary hover:bg-surface-muted lg:hidden"
            onClick={() => setMobileOpen(false)}
            aria-label="Close navigation"
          >
            <X className="h-5 w-5" />
          </button>
        </div>

        <nav className="space-y-1" aria-label="Primary Navigation">
          {NAV_ITEMS.map((item) => {
            const Icon = item.icon;
            const isActive = activeRoute === item.id;
            return (
              <button
                key={item.id}
                type="button"
                onClick={() => {
                  onNavigate(item.id);
                  setMobileOpen(false);
                }}
                className={`flex w-full items-center gap-3 rounded-md px-3 py-2.5 text-sm font-medium transition-colors ${
                  isActive
                    ? 'bg-brand-tint text-brand-primary'
                    : 'text-ink-secondary hover:bg-surface-muted hover:text-ink-primary'
                }`}
              >
                <Icon className="h-4 w-4 shrink-0" />
                <span>{item.label}</span>
              </button>
            );
          })}
        </nav>
      </div>

      <div className="rounded-lg border border-border-subtle bg-surface-muted p-3">
        <div className="text-xs font-medium text-ink-muted">Dietary Lock</div>
        <div className="mt-1.5 inline-flex items-center rounded-pill border border-status-freshBorder bg-status-freshBg px-2.5 py-0.5 text-xs font-semibold text-status-freshText">
          {dietaryPreference}
        </div>
      </div>
    </div>
  );

  return (
    <div className="min-h-screen bg-canvas text-ink-primary">
      {/* Desktop fixed 240px sidebar */}
      <aside className="fixed inset-y-0 left-0 z-30 hidden w-[var(--sidebar-width)] lg:block">
        {sidebarContent}
      </aside>

      {/* Mobile drawer */}
      {mobileOpen && (
        <div className="fixed inset-0 z-40 flex lg:hidden">
          <div
            className="fixed inset-0 bg-ink-primary/25"
            onClick={() => setMobileOpen(false)}
            aria-hidden="true"
          />
          <aside className="relative z-50 w-[var(--sidebar-width)] shadow-drawer">
            {sidebarContent}
          </aside>
        </div>
      )}

      {/* Main Content */}
      <div className="lg:pl-[var(--sidebar-width)]">
        <header className="flex items-center justify-between border-b border-border-subtle bg-surface px-4 py-3 lg:hidden">
          <button
            type="button"
            onClick={() => setMobileOpen(true)}
            className="rounded-md p-1.5 text-ink-primary hover:bg-surface-muted"
            aria-label="Open navigation"
          >
            <Menu className="h-5 w-5" />
          </button>
          <span className="text-base font-semibold text-ink-primary">Matra</span>
          <span className="rounded-pill bg-status-freshBg px-2 py-0.5 text-xs font-semibold text-status-freshText">
            {dietaryPreference}
          </span>
        </header>

        <main className="mx-auto max-w-content p-4 md:p-6">{children}</main>
      </div>
    </div>
  );
}
