import { useQuery } from '@tanstack/react-query';
import { Navigate, Route, Routes } from 'react-router-dom';
import { AppShell } from './components/AppShell';
import { LoginPage } from './features/auth/LoginPage';
import { RegisterPage } from './features/auth/RegisterPage';
import { ProtectedRoute, PublicOnlyRoute } from './features/auth/RouteGuards';
import { apiClient } from './lib/api-client';
import { queryKeys } from './lib/query-keys';

function DashboardPage() {
  const healthQuery = useQuery({
    queryKey: queryKeys.health,
    queryFn: apiClient.getHealth,
    retry: false,
  });

  return (
    <div className="space-y-4">
      <section className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
        <div className="flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-semibold text-ink-primary">
              Matra Kitchen Foundation
            </h1>
            <p className="mt-1 text-sm text-ink-secondary">
              Daylight kitchen design tokens, Flyway schema, and API proxy are wired.
            </p>
          </div>
          <button
            type="button"
            onClick={() => healthQuery.refetch()}
            className="rounded-md bg-brand-primary px-4 py-2 text-sm font-medium text-ink-onBrand transition-colors hover:bg-brand-hover"
          >
            What Can I Cook Now?
          </button>
        </div>
      </section>

      <section className="grid gap-4 md:grid-cols-2">
        <div className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
          <h2 className="text-base font-semibold text-ink-primary">Remaining Daily Macros</h2>
          <div className="mt-4 grid grid-cols-4 gap-3">
            <div>
              <div className="text-xs text-ink-muted">Calories</div>
              <div className="tabular-nums mt-1 text-xl font-semibold text-macro-calories">
                1,850
              </div>
            </div>
            <div>
              <div className="text-xs text-ink-muted">Protein</div>
              <div className="tabular-nums mt-1 text-xl font-semibold text-macro-protein">
                140g
              </div>
            </div>
            <div>
              <div className="text-xs text-ink-muted">Carbs</div>
              <div className="tabular-nums mt-1 text-xl font-semibold text-macro-carbs">
                180g
              </div>
            </div>
            <div>
              <div className="text-xs text-ink-muted">Fats</div>
              <div className="tabular-nums mt-1 text-xl font-semibold text-macro-fats">
                60g
              </div>
            </div>
          </div>
        </div>

        <div className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
          <h2 className="text-base font-semibold text-ink-primary">Backend Connectivity</h2>
          <div className="mt-3 space-y-2 text-sm">
            {healthQuery.isLoading ? (
              <p className="text-ink-muted">Checking `/api/v1/health`…</p>
            ) : healthQuery.isError ? (
              <p className="text-status-urgentText">
                API offline (start Spring Boot on port 8080 to verify live health).
              </p>
            ) : (
              <div className="flex flex-wrap gap-2">
                <span className="rounded-pill bg-status-freshBg px-3 py-1 text-xs font-medium text-status-freshText">
                  API: {healthQuery.data?.status}
                </span>
                <span className="rounded-pill bg-status-freshBg px-3 py-1 text-xs font-medium text-status-freshText">
                  Postgres: {healthQuery.data?.postgres}
                </span>
                <span className="rounded-pill bg-status-freshBg px-3 py-1 text-xs font-medium text-status-freshText">
                  Redis: {healthQuery.data?.redis}
                </span>
              </div>
            )}
          </div>
        </div>
      </section>
    </div>
  );
}

function SectionPlaceholder({ title, description }: { title: string; description: string }) {
  return (
    <section className="rounded-xl border border-border-subtle bg-surface p-card shadow-card">
      <h1 className="text-xl font-semibold text-ink-primary">{title}</h1>
      <p className="mt-1 text-sm text-ink-secondary">{description}</p>
    </section>
  );
}

export function App() {
  return (
    <Routes>
      <Route element={<PublicOnlyRoute />}>
        <Route path="/login" element={<LoginPage />} />
        <Route path="/register" element={<RegisterPage />} />
      </Route>

      <Route element={<ProtectedRoute />}>
        <Route element={<AppShell />}>
          <Route path="/" element={<DashboardPage />} />
          <Route
            path="/inventory"
            element={
              <SectionPlaceholder
                title="Kitchen Inventory"
                description="Track fridge and pantry items with expiry status."
              />
            }
          />
          <Route
            path="/history"
            element={
              <SectionPlaceholder
                title="Meal History"
                description="Review cooked meals and daily macro intake."
              />
            }
          />
          <Route
            path="/grocery"
            element={
              <SectionPlaceholder
                title="Smart Grocery List"
                description="Restock items needed for your upcoming meals."
              />
            }
          />
          <Route
            path="/profile"
            element={
              <SectionPlaceholder
                title="Profile & Goals"
                description="Configure dietary preference and macro targets."
              />
            }
          />
        </Route>
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

export default App;
