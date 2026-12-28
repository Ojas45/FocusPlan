import axios, { type AxiosError, type AxiosResponse, type InternalAxiosRequestConfig } from 'axios'
import { tokenStore, type Tokens } from './tokenStore'

export type TokenResponse = {
  accessToken: string
  tokenType: 'Bearer'
  expiresIn: number
  refreshToken: string
  refreshTokenExpiresAt: string
}

type RetryableConfig = InternalAxiosRequestConfig & {
  /** Set once the request has been retried after a refresh, so it never loops. */
  _retried?: boolean
  /** The access token this request was sent with. */
  _accessToken?: string
}

/** Endpoints that must never trigger a refresh-and-retry. */
const AUTH_PATHS = ['/auth/login', '/auth/signup', '/auth/refresh', '/auth/logout', '/auth/config', '/auth/signup-check', '/auth/firebase']

/**
 * Same origin in development (Vite proxies /api). In production VITE_API_URL points at the API host,
 * e.g. https://focusplan-api.onrender.com, which must list this site in CORS_ALLOWED_ORIGINS.
 */
export const API_ORIGIN = (import.meta.env.VITE_API_URL ?? '').replace(/\/+$/, '')

export const api = axios.create({
  baseURL: `${API_ORIGIN}/api/v1`,
  headers: { 'Content-Type': 'application/json' },
})

let sessionExpiredHandler: () => void = () => {}

/** Registers what happens when the session can't be renewed (the auth context logs the user out). */
export function onSessionExpired(handler: () => void): () => void {
  sessionExpiredHandler = handler
  return () => {
    if (sessionExpiredHandler === handler) sessionExpiredHandler = () => {}
  }
}

function isAuthPath(url: string | undefined): boolean {
  return !!url && AUTH_PATHS.some((path) => url.endsWith(path))
}

export function toTokens(response: TokenResponse): Tokens {
  return { accessToken: response.accessToken, refreshToken: response.refreshToken }
}

api.interceptors.request.use((config: RetryableConfig) => {
  const tokens = tokenStore.get()
  if (tokens && !isAuthPath(config.url)) {
    config.headers.set('Authorization', `Bearer ${tokens.accessToken}`)
    config._accessToken = tokens.accessToken
  }
  return config
})

/**
 * Runs `task` while holding a cross-tab lock, so two tabs never spend the same refresh token
 * (the server treats a replayed refresh token as theft and ends every session).
 */
function withRefreshLock<T>(task: () => Promise<T>): Promise<T> {
  if (typeof navigator !== 'undefined' && navigator.locks) {
    return navigator.locks.request('focusplan-token-refresh', task)
  }
  return task()
}

let inFlightRefresh: Promise<Tokens | null> | null = null

/**
 * Gets a fresh access token. Concurrent callers in this tab share one request. Resolves to null
 * when the session is over (refresh token rejected); rejects on network or server errors.
 */
export function refreshTokens(staleAccessToken?: string): Promise<Tokens | null> {
  inFlightRefresh ??= withRefreshLock(async () => {
    const current = tokenStore.get()
    if (!current) return null
    // Another tab (or an earlier refresh) already replaced the token this request used.
    if (staleAccessToken && current.accessToken !== staleAccessToken) return current

    try {
      const { data } = await api.post<TokenResponse>('/auth/refresh', { refreshToken: current.refreshToken })
      const next = toTokens(data)
      tokenStore.set(next)
      return next
    } catch (error) {
      if (axios.isAxiosError(error) && (error.response?.status === 401 || error.response?.status === 400)) {
        tokenStore.clear()
        return null
      }
      throw error
    }
  }).finally(() => {
    inFlightRefresh = null
  })
  return inFlightRefresh
}

api.interceptors.response.use(
  (response: AxiosResponse) => response,
  async (error: AxiosError) => {
    const config = error.config as RetryableConfig | undefined
    if (error.response?.status !== 401 || !config || config._retried || isAuthPath(config.url)) {
      throw error
    }
    if (!tokenStore.get()) {
      sessionExpiredHandler()
      throw error
    }

    config._retried = true
    const tokens = await refreshTokens(config._accessToken)
    if (!tokens) {
      sessionExpiredHandler()
      throw error
    }
    config.headers.set('Authorization', `Bearer ${tokens.accessToken}`)
    return api(config)
  },
)
