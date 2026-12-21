import { Client } from '@stomp/stompjs'
import { api } from '../api/client'
import type { Leaderboard, Presence, RoomTimer } from '../api/rooms'
import { tokenStore } from '../api/tokenStore'

export type RoomEvent =
  | { type: 'presence'; userId: string; presence?: Presence | null }
  | { type: 'online'; userId: string; online: boolean }
  | { type: 'members' }
  | {
      type: 'timer'
      event: 'focus-started' | 'break-started' | 'paused' | 'resumed' | 'finished' | 'stopped' | 'updated'
      timer?: RoomTimer | null
    }
  | { type: 'leaderboard'; leaderboard: Leaderboard }

export type Connection = 'connecting' | 'live' | 'offline'

type Handlers = {
  onEvent: (event: RoomEvent) => void
  onConnection: (state: Connection) => void
  /** Called on every (re)connect, to catch up on anything missed while disconnected. */
  onResync: () => void
}

/** How often the client tells the server it still has the room open (the server forgets after 75 s). */
const PING_MS = 30_000

/** ws(s)://<api origin>/ws in production, or this origin (the dev/preview proxy) otherwise. */
export function socketUrl(): string {
  const base = import.meta.env.VITE_API_URL?.replace(/\/+$/, '')
  if (base) return base.replace(/^http/, 'ws') + '/ws'
  return `${location.protocol === 'https:' ? 'wss' : 'ws'}://${location.host}/ws`
}

/** True when the JWT expires within `marginSeconds` (or can't be read). */
export function expiresSoon(token: string, marginSeconds = 60, now = Date.now()): boolean {
  try {
    const payload = JSON.parse(atob(token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/'))) as { exp?: number }
    return !payload.exp || payload.exp * 1000 - now < marginSeconds * 1000
  } catch {
    return true
  }
}

/**
 * The socket only checks the token on connect, so make sure it's fresh first. An API call with an
 * expired token makes the shared client refresh it (once, across tabs); we never refresh ourselves.
 */
async function freshAccessToken(): Promise<string | null> {
  const tokens = tokenStore.get()
  if (!tokens) return null
  if (expiresSoon(tokens.accessToken)) {
    await api.get('/users/me').catch(() => {})
  }
  return tokenStore.get()?.accessToken ?? null
}

/** Subscribes to a room's live events. Reconnects on its own; returns a function that disconnects. */
export function connectRoom(roomId: string, handlers: Handlers): () => void {
  let ping: ReturnType<typeof setInterval> | undefined
  const client = new Client({
    brokerURL: socketUrl(),
    reconnectDelay: 3_000,
    heartbeatIncoming: 20_000,
    heartbeatOutgoing: 20_000,
    beforeConnect: async () => {
      handlers.onConnection('connecting')
      const token = await freshAccessToken()
      client.connectHeaders = token ? { Authorization: `Bearer ${token}` } : {}
    },
    onConnect: () => {
      client.subscribe(`/topic/rooms/${roomId}`, (message) => {
        try {
          handlers.onEvent(JSON.parse(message.body) as RoomEvent)
        } catch {
          // ignore malformed messages
        }
      })
      clearInterval(ping)
      ping = setInterval(() => client.publish({ destination: `/app/rooms/${roomId}/ping` }), PING_MS)
      handlers.onConnection('live')
      handlers.onResync()
    },
    onWebSocketClose: () => {
      clearInterval(ping)
      handlers.onConnection('offline')
    },
  })
  client.activate()
  return () => {
    clearInterval(ping)
    void client.deactivate()
  }
}
