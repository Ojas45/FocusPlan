import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { authApi, type LoginInput, type SignupInput, type User } from '../api/auth'
import { onSessionExpired } from '../api/client'
import { tokenStore } from '../api/tokenStore'
import { AuthContext, type AuthStatus } from './authContext'

const EXPIRED = 'Your session has expired. Please log in again.'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus>(() => (tokenStore.get() ? 'loading' : 'anonymous'))
  const [user, setUser] = useState<User | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const signOutLocally = useCallback((message: string | null) => {
    setUser(null)
    setStatus('anonymous')
    setNotice(message)
  }, [])

  // Restore the session on load. The client refreshes the access token if it has expired.
  useEffect(() => {
    if (!tokenStore.get()) return
    let cancelled = false
    authApi
      .me()
      .then((me) => {
        if (cancelled) return
        setUser(me)
        setStatus('authenticated')
      })
      .catch(() => {
        if (!cancelled) signOutLocally(tokenStore.get() ? 'We couldn’t restore your session. Please log in.' : null)
      })
    return () => {
      cancelled = true
    }
  }, [signOutLocally])

  useEffect(() => onSessionExpired(() => signOutLocally(EXPIRED)), [signOutLocally])

  // Logging out in another tab logs this one out too.
  useEffect(
    () =>
      tokenStore.subscribe((tokens) => {
        if (!tokens) signOutLocally(null)
      }),
    [signOutLocally],
  )

  const login = useCallback(async (input: LoginInput) => {
    await authApi.login(input)
    const me = await authApi.me()
    setUser(me)
    setStatus('authenticated')
    setNotice(null)
  }, [])

  const signup = useCallback(
    async (input: SignupInput) => {
      await authApi.signup(input)
      await login({ email: input.email, password: input.password })
    },
    [login],
  )

  const logout = useCallback(async () => {
    try {
      await authApi.logout()
    } finally {
      signOutLocally(null)
    }
  }, [signOutLocally])

  const deleteAccount = useCallback(
    async (password: string) => {
      await authApi.deleteAccount(password)
      tokenStore.clear()
      signOutLocally('Your account and all of its data have been deleted.')
    },
    [signOutLocally],
  )

  const value = useMemo(
    () => ({ status, user, notice, login, signup, logout, deleteAccount }),
    [status, user, notice, login, signup, logout, deleteAccount],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
