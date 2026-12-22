import { render, screen } from '@testing-library/react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { describe, expect, it } from 'vitest'
import { AuthContext, type AuthContextValue, type AuthStatus } from './authContext'
import { RedirectIfAuthenticated, RequireAuth } from './RouteGuards'

function renderAt(path: string, status: AuthStatus, state?: unknown) {
  const value: AuthContextValue = {
    status,
    user: status === 'authenticated' ? { id: '1', email: 'a@b.com', timezone: 'UTC', createdAt: '' } : null,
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
  }
  return render(
    <AuthContext.Provider value={value}>
      <MemoryRouter initialEntries={[{ pathname: path, state }]}>
        <Routes>
          <Route element={<RedirectIfAuthenticated />}>
            <Route path="/login" element={<p>login page</p>} />
          </Route>
          <Route element={<RequireAuth />}>
            <Route path="/today" element={<p>today page</p>} />
            <Route path="/stats" element={<p>stats page</p>} />
          </Route>
        </Routes>
      </MemoryRouter>
    </AuthContext.Provider>,
  )
}

describe('route guards', () => {
  it('sends anonymous users from a protected page to login', () => {
    renderAt('/stats', 'anonymous')
    expect(screen.getByText('login page')).toBeInTheDocument()
  })

  it('shows protected pages to logged-in users', () => {
    renderAt('/stats', 'authenticated')
    expect(screen.getByText('stats page')).toBeInTheDocument()
  })

  it('shows a spinner while the session is being restored', () => {
    renderAt('/stats', 'loading')
    expect(screen.getByRole('status')).toBeInTheDocument()
    expect(screen.queryByText('stats page')).not.toBeInTheDocument()
    expect(screen.queryByText('login page')).not.toBeInTheDocument()
  })

  it('sends logged-in users from login back to the page they asked for', () => {
    renderAt('/login', 'authenticated', { from: { pathname: '/stats', search: '', hash: '' } })
    expect(screen.getByText('stats page')).toBeInTheDocument()
  })

  it('sends logged-in users from login to Today by default', () => {
    renderAt('/login', 'authenticated')
    expect(screen.getByText('today page')).toBeInTheDocument()
  })
})
