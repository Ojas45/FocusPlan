import { createContext, useContext } from 'react'
import type { LoginInput, SignupInput, User } from '../api/auth'

export type AuthStatus = 'loading' | 'authenticated' | 'anonymous'

/** `emailSent`: we just sent the link, so asking for another right away makes no sense. */
export type PendingConfirmation = { email: string; timezone: string; emailSent: boolean }

export type AuthContextValue = {
  status: AuthStatus
  user: User | null
  /** A one-off message for the login page, e.g. after the session expired. */
  notice: string | null
  /** Set while a new account waits for the link in its email to be opened. */
  pendingConfirmation: PendingConfirmation | null
  /** Resolves without logging in if the email isn't confirmed yet; `pendingConfirmation` is then set. */
  login: (input: LoginInput) => Promise<void>
  signup: (input: SignupInput) => Promise<void>
  /** Logs in if the email has been confirmed by now; false if it hasn't. */
  checkConfirmation: () => Promise<boolean>
  resendConfirmation: () => Promise<void>
  loginWithGoogle: () => Promise<void>
  sendPasswordReset: (email: string) => Promise<void>
  logout: () => Promise<void>
  /** Deletes the account, then signs out with a notice. Needs the password, or signing in with Google again. */
  deleteAccount: (proof: { password: string } | 'google') => Promise<void>
}

export const AuthContext = createContext<AuthContextValue | null>(null)

export function useAuth(): AuthContextValue {
  const value = useContext(AuthContext)
  if (!value) throw new Error('useAuth must be used inside <AuthProvider>')
  return value
}
