import { describe, expect, it } from 'vitest'
import type { FocusSession } from '../api/focus'
import { breakMinutesAfter, liveFocusedSeconds, remainingSeconds } from './timer'

const session = (over: Partial<FocusSession> = {}): FocusSession => ({
  id: 's1',
  status: 'RUNNING',
  plannedMinutes: 25,
  startedAt: '2027-03-01T09:00:00Z',
  focusedSeconds: 600,
  serverTime: '2027-03-01T09:10:00Z',
  ...over,
})

describe('focus timer', () => {
  it("adds the time since the server's answer while running", () => {
    expect(liveFocusedSeconds(session(), 1_000, 6_000)).toBe(605)
  })

  it('stays frozen while paused', () => {
    expect(liveFocusedSeconds(session({ status: 'PAUSED' }), 1_000, 60_000)).toBe(600)
  })

  it('counts down from the planned length and never goes negative', () => {
    expect(remainingSeconds(session(), 600)).toBe(900)
    expect(remainingSeconds(session(), 2_000)).toBe(0)
    expect(remainingSeconds(session({ plannedMinutes: undefined }), 600)).toBeNull()
  })

  it('makes every fourth break a long one', () => {
    expect(breakMinutesAfter(1)).toBe(5)
    expect(breakMinutesAfter(3)).toBe(5)
    expect(breakMinutesAfter(4)).toBe(15)
    expect(breakMinutesAfter(8)).toBe(15)
  })
})
