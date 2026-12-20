import { api, toTokens, type TokenResponse } from './client'
import { tokenStore } from './tokenStore'

export type User = {
  id: string
  email: string
  timezone: string
  createdAt: string
}

export type SignupInput = { email: string; password: string; timezone: string }
export type LoginInput = { email: string; password: string }

export const authApi = {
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
  async deleteAccount(password: string): Promise<void> {
    await api.delete('/users/me', { data: { password } })
  },

  async me(): Promise<User> {
    const { data } = await api.get<User>('/users/me')
    return data
  },
}
