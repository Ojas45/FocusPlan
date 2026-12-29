import { api, toTokens, type TokenResponse } from './client'
import { tokenStore } from './tokenStore'

export type User = {
  id: string
  email: string
  timezone: string
  createdAt: string
  /** False for accounts that sign in through Firebase. */
  hasPassword?: boolean
  /** Runs this site, and may read the feedback. */
  owner?: boolean
}

export type SignupInput = { email: string; password: string; timezone: string }
export type LoginInput = { email: string; password: string }

/** Public values that name our Firebase project. */
export type FirebaseConfig = { projectId: string; apiKey: string }

export const authApi = {
  /** `firebase` is missing when the server doesn't use it. */
  async config(): Promise<{ firebase?: FirebaseConfig }> {
    const { data } = await api.get<{ firebase?: FirebaseConfig }>('/auth/config')
    return data
  },

  /** Rejects with a 409 if the email already has an account here. */
  async checkSignup(email: string): Promise<void> {
    await api.post('/auth/signup-check', { email })
  },

  /** Swaps a Firebase ID token for our session. The time zone is used if this creates the account. */
  async firebase(idToken: string, timezone: string): Promise<void> {
    const { data } = await api.post<TokenResponse>('/auth/firebase', { idToken, timezone })
    tokenStore.set(toTokens(data))
  },

  async signup(input: SignupInput): Promise<User> {
    const { data } = await api.post<User>('/auth/signup', input)
    return data
  },

  async login(input: LoginInput): Promise<void> {
    const { data } = await api.post<TokenResponse>('/auth/login', input)
    tokenStore.set(toTokens(data))
  },

  /** Ends the session on the server too. Local tokens are cleared even if the server call fails. */
  async logout(): Promise<void> {
    const tokens = tokenStore.get()
    try {
      if (tokens) await api.post('/auth/logout', { refreshToken: tokens.refreshToken })
    } finally {
      tokenStore.clear()
    }
  },

  /** Permanently deletes the account and all its data. Doesn't touch local tokens; the caller signs out. */
  async deleteAccount(proof: { password: string } | { firebaseToken: string }): Promise<void> {
    await api.delete('/users/me', { data: proof })
  },

  async me(): Promise<User> {
    const { data } = await api.get<User>('/users/me')
    return data
  },
}
