import { useState, type ReactNode } from 'react';
import { NavLink, Outlet, useLocation } from 'react-router-dom';
import { useQuery } from '@tanstack/react-query';
import {
  ChefHat,
  History,
  LayoutDashboard,
  LogOut,
  Menu,
  Refrigerator,
  ShoppingCart,
  User,
  X,
} from 'lucide-react';
import { useAuth } from '../features/auth/AuthContext';
import { OnboardingModal } from '../features/profile/OnboardingModal';
import { apiClient, type DietaryPreference } from '../lib/api-client';
import { queryKeys } from '../lib/query-keys';

export type NavRoute = 'dashboard' | 'inventory' | 'history' | 'grocery' | 'profile';

interface AppShellProps {
  dietaryPreference?: DietaryPreference;
  children?: ReactNode;
}

function DietaryBadge({
  preference,
  compact = false,
}: {
  preference?: DietaryPreference;
  compact?: boolean;
}) {
  const isSet = Boolean(preference);
  return (
    <span
      className={`inline-flex items-center rounded-pill border font-semibold ${
        compact ? 'px-2 py-0.5 text-xs' : 'px-2.5 py-0.5 text-xs'
      } ${
        isSet
          ? 'border-status-freshBorder bg-status-freshBg text-status-freshText'
          : 'border-border-subtle bg-surface-chip text-ink-muted'
      }`}
    >
      {preference ?? 'Not set'}
    </span>
  );
}

const NAV_ITEMS: Array<{
  id: NavRoute;
  to: string;
  label: string;
  icon: typeof LayoutDashboard;
}> = [
  { id: 'dashboard', to: '/', label: 'Dashboard', icon: LayoutDashboard },
  { id: 'inventory', to: '/inventory', label: 'Kitchen Inventory', icon: Refrigerator },
  { id: 'history', to: '/history', label: 'Meal History', icon: History },
  { id: 'grocery', to: '/grocery', label: 'Smart Grocery List', icon: ShoppingCart },
  { id: 'profile', to: '/profile', label: 'Profile & Goals', icon: User },
];

export function AppShell({ dietaryPreference, children }: AppShellProps) {
  const [mobileOpen, setMobileOpen] = useState(false);
  const { user, logout } = useAuth();
  const location = useLocation();

  const profileQuery = useQuery({
    queryKey: queryKeys.profile.me,
    queryFn: apiClient.profile.get,
  });

  const resolvedDietaryPreference =
    dietaryPreference ??
    (profileQuery.data?.profileCompleted ? profileQuery.data.dietaryPreference : undefined);

  const showOnboardingModal =
    !profileQuery.isLoading &&
    Boolean(profileQuery.data) &&
    !profileQuery.data?.profileCompleted &&
    location.pathname !== '/profile';

  const sidebarContent = (
    <div className="flex h-full flex-col justify-between border-r border-border-subtle bg-surface p-4">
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
            return (
              <NavLink
                key={item.id}
                to={item.to}
                end={item.to === '/'}
                onClick={() => setMobileOpen(false)}
                className={({ isActive }) =>
                  `flex w-full items-center gap-3 rounded-md px-3 py-2.5 text-sm font-medium transition-colors ${
                    isActive
                      ? 'bg-brand-tint text-brand-primary'
                      : 'text-ink-secondary hover:bg-surface-muted hover:text-ink-primary'
                  }`
                }
              >
                <Icon className="h-4 w-4 shrink-0" />
                <span>{item.label}</span>
              </NavLink>
            );
          })}
        </nav>
      </div>

      <div className="space-y-2.5">
        <div className="rounded-lg border border-border-subtle bg-surface-muted p-3">
          <div className="text-xs font-medium text-ink-muted">Dietary Lock</div>
          <div className="mt-1.5">
            <DietaryBadge preference={resolvedDietaryPreference} />
          </div>
        </div>

        <div className="rounded-lg border border-border-subtle bg-surface-muted p-3">
          {user?.email && (
            <div className="truncate text-xs font-medium text-ink-secondary" title={user.email}>
              {user.email}
            </div>
          )}
          <button
            type="button"
            onClick={logout}
            className="mt-2 flex w-full items-center justify-center gap-2 rounded-md border border-border-subtle bg-surface px-3 py-1.5 text-xs font-medium text-ink-primary transition-colors hover:bg-surface-subtle"
          >
            <LogOut className="h-3.5 w-3.5" />
            <span>Log out</span>
          </button>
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
          <DietaryBadge preference={resolvedDietaryPreference} compact />
        </header>

        <main className="mx-auto max-w-content p-4 md:p-6">{children ?? <Outlet />}</main>
      </div>

      {showOnboardingModal && <OnboardingModal />}
    </div>
  );
}
