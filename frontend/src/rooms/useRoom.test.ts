import { describe, expect, it } from 'vitest'
import { secondsLeft } from './useRoom'

describe('secondsLeft', () => {
  it('counts down from when the value arrived, never up', () => {
    const value = { remainingSeconds: 300, receivedAt: 10_000 }
    expect(secondsLeft(value, 10_000)).toBe(300)
    expect(secondsLeft(value, 70_500)).toBe(240)
    expect(secondsLeft(value, 9_000)).toBe(300) // a tick older than the update
    expect(secondsLeft(value, 10_000_000)).toBe(0)
    expect(secondsLeft(null, 0)).toBe(0)
  })
})
