import { BrowserRouter, Route, Routes } from 'react-router'
import { AuthProvider } from './auth/AuthProvider'
import { RedirectIfAuthenticated, RequireAuth } from './auth/RouteGuards'
import { AppShell } from './layout/AppShell'
import { NotFoundPage } from './pages/NotFoundPage'
import { TermsPage } from './pages/legal/TermsPage'
import { PrivacyPage } from './pages/legal/PrivacyPage'
import { JoinRoomLink } from './pages/rooms/JoinRoomLink'
import { RoomPage } from './pages/rooms/RoomPage'
import { RoomsPage } from './pages/rooms/RoomsPage'
import { FeedbackPage } from './pages/feedback/FeedbackPage'
import { ConnectionsPage } from './pages/connections/ConnectionsPage'
import { SettingsPage } from './pages/settings/SettingsPage'
import { FocusPage } from './pages/focus/FocusPage'
import { BreakdownPage } from './pages/breakdown/BreakdownPage'
import { SchedulePage } from './pages/schedule/SchedulePage'
import { PlannerPage } from './pages/planner/PlannerPage'
import { StatsPage } from './pages/stats/StatsPage'
import { ProgressPage } from './pages/progress/ProgressPage'
import { TodayPage } from './pages/today/TodayPage'
import { LoginPage } from './pages/auth/LoginPage'
import { LandingPage } from './pages/landing/LandingPage'
import { ConfirmEmailPage } from './pages/auth/ConfirmEmailPage'
import { ResetPasswordPage } from './pages/auth/ResetPasswordPage'
import { SignupPage } from './pages/auth/SignupPage'
import { CursorSpray } from './effects/CursorSpray'
import { PageTitle } from './site/PageTitle'
import { ThemeProvider } from './theme/ThemeProvider'

export function AppRoutes() {
  return (
    <Routes>
      {/* Public whether or not you're logged in. */}
      <Route path="/privacy" element={<PrivacyPage />} />
      <Route path="/terms" element={<TermsPage />} />

      <Route element={<RedirectIfAuthenticated />}>
        <Route index element={<LandingPage />} />
        <Route path="/login" element={<LoginPage />} />
        <Route path="/signup" element={<SignupPage />} />
        <Route path="/confirm-email" element={<ConfirmEmailPage />} />
        <Route path="/reset-password" element={<ResetPasswordPage />} />
      </Route>

      <Route element={<RequireAuth />}>
        <Route element={<AppShell />}>
          <Route path="/today" element={<TodayPage />} />
          <Route path="/planner" element={<PlannerPage />} />
          <Route path="/planner/breakdown" element={<BreakdownPage />} />
          <Route path="/schedule" element={<SchedulePage />} />
          <Route path="/focus" element={<FocusPage />} />
          <Route path="/rooms" element={<RoomsPage />} />
          <Route path="/rooms/join/:code" element={<JoinRoomLink />} />
          <Route path="/rooms/:roomId" element={<RoomPage />} />
          <Route path="/stats" element={<StatsPage />} />
          <Route path="/progress" element={<ProgressPage />} />
          <Route path="/connections" element={<ConnectionsPage />} />
          <Route path="/feedback" element={<FeedbackPage />} />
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
      <CursorSpray />
      <AuthProvider>
        <BrowserRouter>
          <PageTitle />
          <AppRoutes />
        </BrowserRouter>
      </AuthProvider>
    </ThemeProvider>
  )
}
