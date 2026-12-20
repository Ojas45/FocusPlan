import { useCallback, useEffect, useReducer, useRef } from 'react'
import { roomsApi, type Leaderboard, type Member, type RoomDetail, type RoomTimer } from '../api/rooms'
import { connectRoom, type Connection, type RoomEvent } from './roomSocket'

/**
 * Server values arrive with `remainingSeconds` "as of now"; we note when (on the monotonic clock) so
 * countdowns can tick locally without trusting the device's wall clock.
 */
export type Synced<T> = T & { receivedAt: number }

export type LiveMember = Omit<Member, 'presence'> & {
  presence: Synced<NonNullable<Member['presence']>> | null
}

export type RoomState = {
  room: Omit<RoomDetail, 'members' | 'timer' | 'leaderboard'> | null
  members: LiveMember[]
  timer: Synced<RoomTimer> | null
  leaderboard: Leaderboard | null
  connection: Connection
  /** Set when the room can't be loaded (e.g. it no longer exists, or you left it). */
  gone: boolean
}

type Action =
  | { type: 'loaded'; room: RoomDetail; at: number }
  | { type: 'event'; event: RoomEvent; at: number }
  | { type: 'timer'; timer: RoomTimer | null; at: number }
  | { type: 'connection'; connection: Connection }
  | { type: 'gone' }

const initial: RoomState = {
  room: null,
  members: [],
  timer: null,
  leaderboard: null,
  connection: 'connecting',
  gone: false,
}

function sync<T>(value: T | null | undefined, at: number): Synced<T> | null {
  return value ? { ...value, receivedAt: at } : null
}

function reducer(state: RoomState, action: Action): RoomState {
  switch (action.type) {
    case 'loaded': {
      const { members, timer, leaderboard, ...room } = action.room
      return {
        ...state,
        room,
        members: members.map((m) => ({
          ...m,
          presence: sync(m.presence, action.at),
        })),
        timer: sync(timer, action.at),
        leaderboard,
        gone: false,
      }
    }
    case 'timer':
      return { ...state, timer: sync(action.timer, action.at) }
    case 'connection':
      return { ...state, connection: action.connection }
    case 'gone':
      return { ...state, gone: true }
    case 'event': {
      const e = action.event
      switch (e.type) {
        case 'presence':
          return {
            ...state,
            members: state.members.map((m) =>
              m.userId === e.userId ? { ...m, presence: sync(e.presence, action.at) } : m,
            ),
          }
        case 'online':
          return {
            ...state,
            members: state.members.map((m) => (m.userId === e.userId ? { ...m, online: e.online } : m)),
          }
        case 'timer':
          return { ...state, timer: sync(e.timer, action.at) }
        case 'leaderboard':
          return { ...state, leaderboard: e.leaderboard }
        default:
          return state
      }
    }
  }
}

/** Seconds left on a synced countdown, at monotonic time `now` (`performance.now()`). */
export function secondsLeft(value: { remainingSeconds?: number; receivedAt: number } | null, now: number): number {
  if (!value || value.remainingSeconds == null) return 0
  // `now` can predate the update by up to a tick; never count that as negative time.
  const elapsed = Math.max(0, now - value.receivedAt) / 1000
  return Math.max(0, Math.ceil(value.remainingSeconds - elapsed))
}

/** A room's state, loaded over REST and kept live over the room's WebSocket topic. */
export function useRoom(roomId: string) {
  const [state, dispatch] = useReducer(reducer, initial)
  const loading = useRef(false)
  const again = useRef(false)

  // One load at a time. A reload asked for mid-load runs once that one finishes, since the earlier
  // answer may predate whatever prompted it (such as our own subscription).
  const reload = useCallback(async () => {
    if (loading.current) {
      again.current = true
      return
    }
    loading.current = true
    try {
      do {
        again.current = false
        try {
          dispatch({ type: 'loaded', room: await roomsApi.get(roomId), at: performance.now() })
        } catch {
          dispatch({ type: 'gone' })
          return
        }
      } while (again.current)
    } finally {
      loading.current = false
    }
  }, [roomId])

  useEffect(() => {
    void reload()
    return connectRoom(roomId, {
      onEvent: (event) => {
        // Membership changed (or ownership moved): the simplest correct thing is to reload.
        if (event.type === 'members') void reload()
        else dispatch({ type: 'event', event, at: performance.now() })
      },
      onConnection: (connection) => dispatch({ type: 'connection', connection }),
      onResync: () => void reload(),
    })
  }, [roomId, reload])

  /** Applies a timer returned by a command right away, without waiting for the broadcast. */
  const setTimer = useCallback(
    (timer: RoomTimer | null) => dispatch({ type: 'timer', timer, at: performance.now() }),
    [],
  )

  return { ...state, reload, setTimer }
}

/** Re-renders every second, for countdowns. */
export function useNow(active = true): number {
  const [now, tick] = useReducer(
    () => performance.now(),
    0,
    () => performance.now(),
  )
  useEffect(() => {
    if (!active) return
    const id = setInterval(tick, 1000)
    return () => clearInterval(id)
  }, [active])
  return now
}
