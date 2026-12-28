import { useCallback, useEffect, useMemo, useState, type ReactNode } from 'react'
import { authApi, type LoginInput, type SignupInput, type User } from '../api/auth'
import { onSessionExpired } from '../api/client'
import { isTemporary, isUnauthorized } from '../api/errors'
import { tokenStore } from '../api/tokenStore'
import { detectTimezone } from '../lib/timezones'
import { AuthContext, type AuthStatus, type PendingConfirmation } from './authContext'
import type { Firebase } from './firebase'
import { getFirebase } from './getFirebase'

const RETRY_MS = 3000
const EXPIRED = 'Your session has expired. Please log in again.'
const DELETED = 'Your account and all of its data have been deleted.'
const DELETED_EXCEPT_SIGN_IN =
  'Your account and all of its data have been deleted, but we couldn’t remove your email from Firebase, the sign-in service. Contact us and we’ll finish it.'

export function AuthProvider({ children }: { children: ReactNode }) {
  const [status, setStatus] = useState<AuthStatus>(() => (tokenStore.get() ? 'loading' : 'anonymous'))
  const [user, setUser] = useState<User | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const [pendingConfirmation, setPendingConfirmation] = useState<PendingConfirmation | null>(null)

  const signOutLocally = useCallback((message: string | null) => {
    setUser(null)
    setStatus('anonymous')
    setNotice(message)
  }, [])

  // Restore the session on load. The client refreshes the access token if it has expired. A server that is asleep or
  // unreachable says nothing about the session, so keep it and keep trying.
  useEffect(() => {
    if (!tokenStore.get()) return
    let cancelled = false
    let retry: number | undefined
    const restore = () => {
      authApi.me().then(
        (me) => {
          if (cancelled) return
          setUser(me)
          setStatus('authenticated')
        },
        (error: unknown) => {
          // No tokens left: the session ended, and whoever ended it has already said so.
          if (cancelled || !tokenStore.get()) return
          if (isTemporary(error)) retry = window.setTimeout(restore, RETRY_MS)
          else signOutLocally('We couldn’t restore your session. Please log in.')
        },
      )
    }
    restore()
    return () => {
      cancelled = true
      window.clearTimeout(retry)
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

  /** Our tokens are stored; load who they belong to. */
  const enter = useCallback(async () => {
    const me = await authApi.me()
    setUser(me)
    setStatus('authenticated')
    setNotice(null)
    setPendingConfirmation(null)
  }, [])

  /** Signed in to Firebase: swap that for our own session. */
  const enterWithFirebase = useCallback(
    async (firebase: Firebase, timezone: string) => {
      await authApi.firebase(await firebase.token(), timezone)
      // Our session takes over from here; Firebase's isn't needed any more.
      await firebase.signOut().catch(() => {})
      await enter()
    },
    [enter],
  )

  const login = useCallback(
    async (input: LoginInput) => {
      try {
        // Accounts from before Firebase have their password with us, so ask our API first.
        await authApi.login(input)
      } catch (error) {
        const firebase = isUnauthorized(error) ? await getFirebase() : null
        if (!firebase) throw error
        await firebase.signIn(input.email, input.password)
        if (await firebase.isConfirmed()) await enterWithFirebase(firebase, detectTimezone())
        else setPendingConfirmation({ email: input.email, timezone: detectTimezone(), emailSent: false })
        return
      }
      await enter()
    },
    [enter, enterWithFirebase],
  )

  const signup = useCallback(
    async (input: SignupInput) => {
      const firebase = await getFirebase()
      if (!firebase) {
        await authApi.signup(input)
        await login({ email: input.email, password: input.password })
        return
      }
      await authApi.checkSignup(input.email)
      await firebase.signUp(input.email, input.password)
      // The account exists now, so a failed email is only something to retry on the next page.
      const emailSent = await firebase.sendConfirmation().then(
        () => true,
        () => false,
      )
      setPendingConfirmation({ email: input.email, timezone: input.timezone, emailSent })
    },
    [login],
  )

  const checkConfirmation = useCallback(async () => {
    const firebase = await getFirebase()
    if (!firebase || !pendingConfirmation || !(await firebase.isConfirmed())) return false
    await enterWithFirebase(firebase, pendingConfirmation.timezone)
    return true
  }, [pendingConfirmation, enterWithFirebase])

  const resendConfirmation = useCallback(async () => {
    await (await getFirebase())?.sendConfirmation()
  }, [])

  const loginWithGoogle = useCallback(async () => {
    const firebase = await getFirebase()
    if (!firebase) return
    await firebase.signInWithGoogle()
    await enterWithFirebase(firebase, detectTimezone())
  }, [enterWithFirebase])

  const sendPasswordReset = useCallback(async (email: string) => {
    await (await getFirebase())?.sendPasswordReset(email)
  }, [])

  const logout = useCallback(async () => {
    try {
      await authApi.logout()
    } finally {
      signOutLocally(null)
    }
  }, [signOutLocally])

  const deleteAccount = useCallback(
    async (proof: { password: string } | 'google') => {
      let leftover = false
      if (proof !== 'google' && user?.hasPassword !== false) {
        await authApi.deleteAccount(proof)
      } else {
        const firebase = await getFirebase()
        if (!firebase || !user) throw new Error('Firebase is not available')
        if (proof === 'google') await firebase.signInWithGoogle()
        else await firebase.signIn(user.email, proof.password)
        await authApi.deleteAccount({ firebaseToken: await firebase.token() })
        await firebase.remove().catch(() => {
          leftover = true
        })
      }
      tokenStore.clear()
      signOutLocally(leftover ? DELETED_EXCEPT_SIGN_IN : DELETED)
    },
    [signOutLocally, user],
  )

  const value = useMemo(
    () => ({
      status,
      user,
      notice,
      pendingConfirmation,
      login,
      signup,
      checkConfirmation,
      resendConfirmation,
      loginWithGoogle,
      sendPasswordReset,
      logout,
      deleteAccount,
    }),
    [
      status,
      user,
      notice,
      pendingConfirmation,
      login,
      signup,
      checkConfirmation,
      resendConfirmation,
      loginWithGoogle,
      sendPasswordReset,
      logout,
      deleteAccount,
    ],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}
