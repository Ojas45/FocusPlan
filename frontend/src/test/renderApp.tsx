import { render } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import type { ReactElement } from 'react'
import { AuthContext, type AuthContextValue } from '../auth/authContext'
import { ThemeProvider } from '../theme/ThemeProvider'

/** Renders a page as a logged-in user, at `path`, with a marker route for where it navigates. */
export function renderAsUser(
  page: ReactElement,
  path = '/page',
  timezone = 'UTC',
  overrides: Partial<AuthContextValue> = {},
) {
  const value: AuthContextValue = {
    status: 'authenticated',
    user: { id: 'u1', email: 'ada@example.com', timezone, createdAt: '' },
    notice: null,
    login: async () => {},
    signup: async () => {},
    pendingConfirmation: null,
    checkConfirmation: async () => false,
    resendConfirmation: async () => {},
    loginWithGoogle: async () => {},
    sendPasswordReset: async () => {},
    logout: async () => {},
    deleteAccount: async () => {},
    ...overrides,
  }
  return render(
    <ThemeProvider>
      <AuthContext.Provider value={value}>
        <MemoryRouter initialEntries={[path]}>
          <Routes>
            <Route path={path} element={page} />
            <Route path="/focus" element={<p>Focus page</p>} />
            <Route path="*" element={<p>Elsewhere</p>} />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </ThemeProvider>,
  )
}
