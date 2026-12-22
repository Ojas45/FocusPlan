import { useCallback, useEffect, useRef, useState } from 'react'
import { focusApi, type FocusSession } from '../api/focus'
import { describeError } from '../api/errors'
import { playSound } from '../sound/player'
import type { SoundEvent } from '../sound/sounds'
import { liveFocusedSeconds } from './timer'

const RESYNC_MS = 30_000

type State = {
  session: FocusSession | null
  /** performance.now() when `session` arrived; anchors the live count. */
  receivedAt: number
  loading: boolean
  error: string | null
}

/**
 * The user's running or paused focus session, kept in step with the server: it refetches every 30 seconds
 * and whenever the tab becomes visible again, so a session paused in another tab shows up here too.
 */
export function useFocusSession() {
  const [state, setState] = useState<State>({ session: null, receivedAt: 0, loading: true, error: null })
  const [now, setNow] = useState(() => performance.now())
  const busy = useRef(false)

  const accept = useCallback((session: FocusSession | null) => {
    const active = session && (session.status === 'RUNNING' || session.status === 'PAUSED') ? session : null
    setState({ session: active, receivedAt: performance.now(), loading: false, error: null })
    setNow(performance.now())
    return session
  }, [])

  const refresh = useCallback(async () => {
    try {
      accept(await focusApi.current())
    } catch (error) {
      setState((s) => ({ ...s, loading: false, error: describeError(error).message }))
    }
  }, [accept])

  useEffect(() => {
    // Initial load, then periodic and on-visibility resyncs.
    // oxlint-disable-next-line react/set-state-in-effect -- async: state is only set after the request resolves
    void refresh()
    const interval = window.setInterval(() => void refresh(), RESYNC_MS)
    const onVisible = () => document.visibilityState === 'visible' && void refresh()
    document.addEventListener('visibilitychange', onVisible)
    return () => {
      window.clearInterval(interval)
      document.removeEventListener('visibilitychange', onVisible)
    }
  }, [refresh])

  // Tick once a second while running so the display moves.
  const running = state.session?.status === 'RUNNING'
  useEffect(() => {
    if (!running) return
    const id = window.setInterval(() => setNow(performance.now()), 1000)
    return () => window.clearInterval(id)
  }, [running])

  /** Runs a server action, then plays its sound and shows its result. Ignores clicks while one is in flight. */
  const act = useCallback(
    async (action: () => Promise<FocusSession>, sound: SoundEvent): Promise<FocusSession | null> => {
      if (busy.current) return null
      busy.current = true
      try {
        const result = await action()
        accept(result)
        playSound(sound)
        return result
      } catch (error) {
        setState((s) => ({ ...s, error: describeError(error).message }))
        void refresh()
        return null
      } finally {
        busy.current = false
      }
    },
    [accept, refresh],
  )

  const session = state.session
  return {
    session,
    loading: state.loading,
    error: state.error,
    focusedSeconds: session ? liveFocusedSeconds(session, state.receivedAt, now) : 0,
    refresh,
    start: (input: { taskId?: string; plannedMinutes?: number }) => act(() => focusApi.start(input), 'timerStart'),
    pause: () => (session ? act(() => focusApi.pause(session.id), 'timerStop') : Promise.resolve(null)),
    resume: () => (session ? act(() => focusApi.resume(session.id), 'timerStart') : Promise.resolve(null)),
    /** `timeUp`: the countdown reached zero, rather than someone pressing End. */
    end: (timeUp = false) => (session ? act(() => focusApi.end(session.id), timeUp ? 'timerDone' : 'timerStop') : Promise.resolve(null)),
  }
}
