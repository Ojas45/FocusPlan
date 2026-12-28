import { cleanup, render, screen, within } from '@testing-library/react'
import { MemoryRouter } from 'react-router'
import { describe, expect, it } from 'vitest'
import { AppRoutes } from './App'
import { AuthContext, type AuthContextValue, type AuthStatus } from './auth/authContext'
import { ThemeProvider } from './theme/ThemeProvider'

function renderAt(path: string, status: AuthStatus) {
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
    <ThemeProvider>
      <AuthContext.Provider value={value}>
        <MemoryRouter initialEntries={[path]}>
          <AppRoutes />
        </MemoryRouter>
      </AuthContext.Provider>
    </ThemeProvider>,
  )
}

describe('routes', () => {
  it('shows the landing page to visitors', () => {
    renderAt('/', 'anonymous')
    expect(screen.getByRole('heading', { level: 1, name: 'Level up your day.' })).toBeInTheDocument()
    expect(screen.getByRole('list', { name: 'Example day' })).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Common questions' })).toBeInTheDocument()
    // Every link to a section leads to one.
    for (const link of within(screen.getByRole('navigation', { name: 'On this page' })).getAllByRole('link')) {
      expect(document.querySelector(link.getAttribute('href')!)).toBeInTheDocument()
    }
  })

  it('sends logged-in users from the landing page to Today', () => {
    renderAt('/', 'authenticated')
    expect(screen.getByRole('navigation', { name: 'Main' })).toBeInTheDocument()
    expect(screen.queryByText('Level up your day.')).not.toBeInTheDocument()
  })

  it('shows the privacy policy to visitors and to logged-in users', () => {
    renderAt('/privacy', 'anonymous')
    expect(screen.getByRole('heading', { level: 1, name: 'Privacy policy' })).toBeInTheDocument()
    cleanup()
    renderAt('/privacy', 'authenticated')
    expect(screen.getByRole('heading', { level: 1, name: 'Privacy policy' })).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Settings' })).toHaveAttribute('href', '/settings')
  })

  it('shows the terms and the Connections page', () => {
    renderAt('/terms', 'anonymous')
    expect(screen.getByRole('heading', { level: 1, name: 'Terms of use' })).toBeInTheDocument()
    cleanup()
    renderAt('/connections', 'authenticated')
    expect(screen.getByRole('heading', { level: 1, name: 'Connections' })).toBeInTheDocument()
  })

  it('links the privacy policy from the landing page', () => {
    renderAt('/', 'anonymous')
    expect(screen.getByRole('link', { name: 'Privacy' })).toHaveAttribute('href', '/privacy')
  })
})
