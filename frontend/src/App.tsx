import { Navigate, Route, Routes } from 'react-router-dom';
import { AppShell } from './components/AppShell';
import { LoginPage } from './features/auth/LoginPage';
import { RegisterPage } from './features/auth/RegisterPage';
import { ProtectedRoute, PublicOnlyRoute } from './features/auth/RouteGuards';
import { DashboardPage } from './features/dashboard/DashboardPage';
import { GroceryPage } from './features/grocery/GroceryPage';
import { MealHistoryPage } from './features/history/MealHistoryPage';
import { InventoryPage } from './features/inventory/InventoryPage';
import { MealOptionsPage } from './features/meal-builder/MealOptionsPage';
import { ProfilePage } from './features/profile/ProfilePage';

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
          <Route path="/history" element={<MealHistoryPage />} />
          <Route path="/grocery" element={<GroceryPage />} />
          <Route path="/profile" element={<ProfilePage />} />
        </Route>
      </Route>

      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  );
}

export default App;
