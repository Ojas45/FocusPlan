/**
 * Where the session's tokens live. Kept in localStorage so a reload or a second tab stays
 * logged in; tabs see each other's changes through the `storage` event.
 */
export type Tokens = {
  accessToken: string
  refreshToken: string
}

type Listener = (tokens: Tokens | null) => void

const STORAGE_KEY = 'focusplan.auth'
const listeners = new Set<Listener>()

function read(): Tokens | null {
  try {
    const raw = localStorage.getItem(STORAGE_KEY)
    if (!raw) return null
    const parsed = JSON.parse(raw) as Partial<Tokens>
    return parsed.accessToken && parsed.refreshToken
      ? { accessToken: parsed.accessToken, refreshToken: parsed.refreshToken }
      : null
  } catch {
    return null
  }
}

function notify(tokens: Tokens | null) {
  listeners.forEach((listener) => listener(tokens))
}

if (typeof window !== 'undefined') {
  window.addEventListener('storage', (event) => {
    if (event.key === STORAGE_KEY || event.key === null) notify(read())
  })
}

export const tokenStore = {
  get: read,

  set(tokens: Tokens) {
    try {
      localStorage.setItem(STORAGE_KEY, JSON.stringify(tokens))
    } catch {
      // Storage unavailable: the session will last until the tab closes.
    }
    notify(tokens)
  },

  clear() {
    try {
      localStorage.removeItem(STORAGE_KEY)
    } catch {
      // ignore
    }
    notify(null)
  },

  /** Called whenever tokens change, in this tab or another one. Returns an unsubscribe function. */
  subscribe(listener: Listener): () => void {
    listeners.add(listener)
    return () => listeners.delete(listener)
  },
}
