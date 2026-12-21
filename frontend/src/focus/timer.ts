import type { FocusSession } from '../api/focus'

/**
 * Focus seconds right now, from the server's figure plus the time since we received it. The client never
 * adds up time on its own clock, so a wrong system clock or a sleeping laptop can't skew the total.
 */
export function liveFocusedSeconds(session: FocusSession, receivedAtMs: number, nowMs: number): number {
  if (session.status !== 'RUNNING') return session.focusedSeconds
  return session.focusedSeconds + Math.max(0, (nowMs - receivedAtMs) / 1000)
}

/** Seconds left in a timed session, or null for an open-ended one. */
export function remainingSeconds(session: FocusSession, focusedSeconds: number): number | null {
  if (!session.plannedMinutes) return null
  // Round up, like any countdown: "15:00" until a whole second has passed, and 0 only when time is up.
  return Math.max(0, Math.ceil(session.plannedMinutes * 60 - focusedSeconds))
}

/** Every fourth break is a long one. */
export function breakMinutesAfter(sessionsCompletedToday: number): number {
  return sessionsCompletedToday > 0 && sessionsCompletedToday % 4 === 0 ? 15 : 5
}

/** The backend's limit for one focus session, in minutes. */
export const MAX_SESSION_MINUTES = 240
export const DEFAULT_SESSION_MINUTES = 25

/** How long a session for a task should run: its estimate, capped at one session's limit, or the default. */
export function sessionMinutesFor(estimatedMinutes?: number | null): number {
  return estimatedMinutes && estimatedMinutes > 0
    ? Math.min(estimatedMinutes, MAX_SESSION_MINUTES)
    : DEFAULT_SESSION_MINUTES
}
