import { BrowserRouter, Route, Routes } from 'react-router'
import { AuthProvider } from './auth/AuthProvider'
import { RedirectIfAuthenticated, RequireAuth } from './auth/RouteGuards'
import { AppShell } from './layout/AppShell'
import { NotFoundPage } from './pages/NotFoundPage'
import { RoomsPage } from './pages/app/pages'
import { PrivacyPage } from './pages/legal/PrivacyPage'
import { SettingsPage } from './pages/settings/SettingsPage'
import { FocusPage } from './pages/focus/FocusPage'
import { PlannerPage } from './pages/planner/PlannerPage'
import { StatsPage } from './pages/stats/StatsPage'
import { TodayPage } from './pages/today/TodayPage'
import { LoginPage } from './pages/auth/LoginPage'
import { LandingPage } from './pages/landing/LandingPage'
import { SignupPage } from './pages/auth/SignupPage'
import { ThemeProvider } from './theme/ThemeProvider'

export function AppRoutes() {
  return (
    <Routes>
      {/* Public whether or not you're logged in. */}
      <Route path="/privacy" element={<PrivacyPage />} />

      <Route element={<RedirectIfAuthenticated />}>
        <Route index element={<LandingPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/signup" element={<SignupPage />} />
      </Route>

      <Route element={<RequireAuth />}>
        <Route element={<AppShell />}>
          <Route path="/today" element={<TodayPage />} />
          <Route path="/planner" element={<PlannerPage />} />
          <Route path="/focus" element={<FocusPage />} />
          <Route path="/rooms" element={<RoomsPage />} />
          <Route path="/stats" element={<StatsPage />} />
          <Route path="/settings" element={<SettingsPage />} />
          <Route path="*" element={<NotFoundPage />} />
        </Route>
      </Route>
    </Routes>
  )
}

export default function App() {
  return (
    <ThemeProvider>
      <AuthProvider>
        <BrowserRouter>
          <AppRoutes />
        </BrowserRouter>
      </AuthProvider>
    </ThemeProvider>
  )
}
