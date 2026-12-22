import { render, screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { useState } from 'react'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '../api/client'
import { tokenStore } from '../api/tokenStore'
import { ConfirmEmailPage } from '../pages/auth/ConfirmEmailPage'
import { LoginPage } from '../pages/auth/LoginPage'
import { ResetPasswordPage } from '../pages/auth/ResetPasswordPage'
import { SignupPage } from '../pages/auth/SignupPage'
import { ThemeProvider } from '../theme/ThemeProvider'
import { AuthProvider } from './AuthProvider'
import { useAuth } from './authContext'
import { getFirebase } from './getFirebase'
import { RedirectIfAuthenticated, RequireAuth } from './RouteGuards'

vi.mock('./getFirebase', () => ({ getFirebase: vi.fn() }))

const firebase = {
  signUp: vi.fn(),
  signIn: vi.fn(),
  signInWithGoogle: vi.fn(),
  sendConfirmation: vi.fn(),
  isConfirmed: vi.fn(),
  token: vi.fn(),
  sendPasswordReset: vi.fn(),
  remove: vi.fn(),
  signOut: vi.fn(),
}

function Today() {
  const { user, deleteAccount } = useAuth()
  const [failed, setFailed] = useState(false)
  const fail = () => setFailed(true)
  return (
    <>
      <p>Today for {user?.email}</p>
      {failed && <p>not deleted</p>}
      <button onClick={() => void deleteAccount({ password: 'a long password' }).catch(fail)}>delete with password</button>
      <button onClick={() => void deleteAccount('google').catch(fail)}>delete with google</button>
    </>
  )
}

function renderAt(path: string) {
  render(
    <ThemeProvider><AuthProvider>
      <MemoryRouter initialEntries={[path]}>
        <Routes>
          <Route element={<RedirectIfAuthenticated />}>
            <Route path="/login" element={<LoginPage />} />
            <Route path="/signup" element={<SignupPage />} />
            <Route path="/confirm-email" element={<ConfirmEmailPage />} />
            <Route path="/reset-password" element={<ResetPasswordPage />} />
          </Route>
          <Route element={<RequireAuth />}>
            <Route path="/today" element={<Today />} />
          </Route>
        </Routes>
      </MemoryRouter>
    </AuthProvider></ThemeProvider>,
  )
}

async function fillIn(button: string) {
  await userEvent.type(await screen.findByLabelText('Email'), 'ada@example.com')
  await userEvent.type(screen.getByLabelText('Password'), 'a long password')
  await userEvent.click(screen.getByRole('button', { name: button }))
}

const signupButton = () => screen.getAllByRole('button').find((b) => b.getAttribute('type') === 'submit')!.textContent!

describe('signing in through Firebase', () => {
  let mock: MockAdapter
  beforeEach(() => {
    mock = new MockAdapter(api)
    tokenStore.clear()
    vi.clearAllMocks()
    for (const fn of Object.values(firebase)) fn.mockResolvedValue(undefined)
    firebase.token.mockResolvedValue('id-token')
    firebase.isConfirmed.mockResolvedValue(true)
    vi.mocked(getFirebase).mockResolvedValue(firebase as never)
    mock.onPost('/auth/signup-check').reply(204)
    mock.onPost('/auth/login').reply(401, { status: 401, detail: 'Invalid email or password' })
    mock.onPost('/auth/firebase').reply(200, { accessToken: 'a', refreshToken: 'r', tokenType: 'Bearer', expiresIn: 900 })
    mock
      .onGet('/users/me')
      .reply(200, { id: 'u1', email: 'ada@example.com', timezone: 'UTC', createdAt: '', hasPassword: false })
  })
  afterEach(() => mock.restore())

  it('signs up, waits for the emailed link, then logs in', async () => {
    firebase.isConfirmed.mockResolvedValue(false)
    renderAt('/signup')
    await screen.findByLabelText('Email')
    await fillIn(signupButton())

    expect(await screen.findByText(/We sent a link to ada@example.com/)).toBeInTheDocument()
    expect(firebase.signUp).toHaveBeenCalledWith('ada@example.com', 'a long password')
    expect(firebase.sendConfirmation).toHaveBeenCalledOnce()
    expect(screen.getByRole('button', { name: /Send a new link in/ })).toBeDisabled()

    await userEvent.click(screen.getByRole('button', { name: 'I’ve confirmed it' }))
    expect(await screen.findByText(/Not confirmed yet/)).toBeInTheDocument()
    expect(mock.history.post.some((r) => r.url === '/auth/firebase')).toBe(false)

    firebase.isConfirmed.mockResolvedValue(true)
    await userEvent.click(screen.getByRole('button', { name: 'I’ve confirmed it' }))
    expect(await screen.findByText('Today for ada@example.com')).toBeInTheDocument()
    expect(firebase.signOut).toHaveBeenCalled()
  })

  it('does not start a Firebase account for an email that already has one here', async () => {
    mock.onPost('/auth/signup-check').reply(409, { status: 409, detail: 'An account with this email already exists' })
    renderAt('/signup')
    await screen.findByLabelText('Email')
    await fillIn(signupButton())
    expect(await screen.findByText('An account with this email already exists')).toBeInTheDocument()
    expect(firebase.signUp).not.toHaveBeenCalled()
  })

  it('still offers to resend when the first email could not be sent', async () => {
    firebase.isConfirmed.mockResolvedValue(false)
    firebase.sendConfirmation.mockRejectedValueOnce({ code: 'auth/too-many-requests' })
    renderAt('/signup')
    await screen.findByLabelText('Email')
    await fillIn(signupButton())
    await userEvent.click(await screen.findByRole('button', { name: 'Send a new link' }))
    expect(await screen.findByText('New link sent.')).toBeInTheDocument()
  })

  it('logs older accounts in with our own password, without Firebase', async () => {
    mock.onPost('/auth/login').reply(200, { accessToken: 'a', refreshToken: 'r', tokenType: 'Bearer', expiresIn: 900 })
    renderAt('/login')
    await fillIn('Log in')
    expect(await screen.findByText('Today for ada@example.com')).toBeInTheDocument()
    expect(firebase.signIn).not.toHaveBeenCalled()
  })

  it('falls back to Firebase when our API does not know the password', async () => {
    renderAt('/login')
    await fillIn('Log in')
    expect(await screen.findByText('Today for ada@example.com')).toBeInTheDocument()
    expect(firebase.signIn).toHaveBeenCalledWith('ada@example.com', 'a long password')
  })

  it('shows a wrong password once both have refused it', async () => {
    firebase.signIn.mockRejectedValue({ code: 'auth/invalid-credential' })
    renderAt('/login')
    await fillIn('Log in')
    expect(await screen.findByText('Invalid email or password')).toBeInTheDocument()
  })

  it('does not try Firebase when our API is limiting attempts', async () => {
    mock.onPost('/auth/login').reply(429, { status: 429, detail: 'Too many attempts' })
    renderAt('/login')
    await fillIn('Log in')
    expect(await screen.findByText('Too many attempts')).toBeInTheDocument()
    expect(firebase.signIn).not.toHaveBeenCalled()
  })

  it('sends an unconfirmed login to the confirmation page', async () => {
    firebase.isConfirmed.mockResolvedValue(false)
    renderAt('/login')
    await fillIn('Log in')
    expect(await screen.findByText(/isn’t confirmed yet/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Send a new link' })).toBeEnabled()
  })

  it('continues with Google, and explains a closed window', async () => {
    firebase.signInWithGoogle.mockRejectedValueOnce({ code: 'auth/popup-closed-by-user' })
    renderAt('/login')
    const google = await screen.findByRole('button', { name: 'Continue with Google' })
    await waitFor(() => expect(google).toBeEnabled())
    await userEvent.click(google)
    expect(await screen.findByText('The Google window was closed before you finished.')).toBeInTheDocument()
    await userEvent.click(google)
    expect(await screen.findByText('Today for ada@example.com')).toBeInTheDocument()
  })

  it('shows the Google button while the server wakes up, and retries until it answers', async () => {
    vi.mocked(getFirebase).mockRejectedValueOnce(new Error('timeout'))
    renderAt('/login')
    const google = await screen.findByRole('button', { name: 'Continue with Google' })
    expect(google).toBeDisabled()
    await waitFor(() => expect(google).toBeEnabled(), { timeout: 4500 })
  })

  it('hides the Google button when Firebase is off', async () => {
    vi.mocked(getFirebase).mockResolvedValue(null)
    renderAt('/login')
    await screen.findByLabelText('Email')
    await waitFor(() => expect(screen.queryByRole('button', { name: 'Continue with Google' })).not.toBeInTheDocument())
  })

  it('hides Google and says resets are unavailable when Firebase is off', async () => {
    vi.mocked(getFirebase).mockResolvedValue(null)
    renderAt('/reset-password')
    expect(await screen.findByText('Password reset isn’t available yet.')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Continue with Google' })).not.toBeInTheDocument()
  })

  it('emails a password reset link', async () => {
    renderAt('/reset-password')
    await userEvent.type(await screen.findByLabelText('Email'), 'ada@example.com')
    await userEvent.click(screen.getByRole('button', { name: 'Send reset link' }))
    expect(await screen.findByText(/a link is on its way/)).toBeInTheDocument()
    expect(firebase.sendPasswordReset).toHaveBeenCalledWith('ada@example.com')
  })

  it('deletes the account after signing in again, and the Firebase sign-in with it', async () => {
    mock.onDelete('/users/me').reply(204)
    tokenStore.set({ accessToken: 'a', refreshToken: 'r' })
    renderAt('/today')
    await userEvent.click(await screen.findByRole('button', { name: 'delete with password' }))
    await waitFor(() => expect(firebase.remove).toHaveBeenCalledOnce())
    expect(firebase.signIn).toHaveBeenCalledWith('ada@example.com', 'a long password')
    expect(JSON.parse(mock.history.delete[0].data)).toEqual({ firebaseToken: 'id-token' })
    expect(tokenStore.get()).toBeNull()
  })

  it('keeps the Firebase sign-in if our API refuses the deletion', async () => {
    mock.onDelete('/users/me').reply(400, { status: 400, detail: "That isn't the login for this account" })
    tokenStore.set({ accessToken: 'a', refreshToken: 'r' })
    renderAt('/today')
    await userEvent.click(await screen.findByRole('button', { name: 'delete with google' }))
    expect(await screen.findByText('not deleted')).toBeInTheDocument()
    expect(mock.history.delete).toHaveLength(1)
    expect(firebase.remove).not.toHaveBeenCalled()
    expect(tokenStore.get()).not.toBeNull()
  })
})
