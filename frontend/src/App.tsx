import { Navigate, Route, Routes } from 'react-router-dom';
import { AppShell } from './components/AppShell';
import { LoginPage } from './features/auth/LoginPage';
import { RegisterPage } from './features/auth/RegisterPage';
import { ProtectedRoute, PublicOnlyRoute } from './features/auth/RouteGuards';
import { DashboardPage } from './features/dashboard/DashboardPage';
import { InventoryPage } from './features/inventory/InventoryPage';
import { MealOptionsPage } from './features/meal-builder/MealOptionsPage';
import { ProfilePage } from './features/profile/ProfilePage';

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
          <Route path="/meals/options" element={<MealOptionsPage />} />
          <Route path="/inventory" element={<InventoryPage />} />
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
          <Route path="/profile" element={<ProfilePage />} />
        </Route>
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

export default App;
