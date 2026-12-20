import { describe, expect, it } from 'vitest'
import { addDays, formatClock, formatMinutes, todayIn, weekDays, weekStart } from './dates'

describe('dates', () => {
  it("reads today in the user's zone, not the browser's", () => {
    const instant = new Date('2027-03-01T20:00:00Z')
    expect(todayIn('UTC', instant)).toBe('2027-03-01')
    expect(todayIn('Asia/Kolkata', instant)).toBe('2027-03-02')
    expect(todayIn('America/Los_Angeles', instant)).toBe('2027-03-01')
  })

  it('adds days across month, year and DST boundaries', () => {
    expect(addDays('2027-02-28', 1)).toBe('2027-03-01')
    expect(addDays('2026-12-31', 1)).toBe('2027-01-01')
    expect(addDays('2027-03-14', 1)).toBe('2027-03-15')
    expect(addDays('2027-03-01', -1)).toBe('2027-02-28')
  })

  it('finds the Monday of the week', () => {
    expect(weekStart('2027-03-01')).toBe('2027-03-01') // Monday
    expect(weekStart('2027-03-07')).toBe('2027-03-01') // Sunday
    expect(weekStart('2027-03-03')).toBe('2027-03-01')
    expect(weekDays('2027-03-01')).toHaveLength(7)
    expect(weekDays('2027-03-01')[6]).toBe('2027-03-07')
  })

  it('formats durations', () => {
    expect(formatMinutes(0)).toBe('0m')
    expect(formatMinutes(45)).toBe('45m')
    expect(formatMinutes(90)).toBe('1h 30m')
    expect(formatMinutes(120)).toBe('2h')
    expect(formatClock(754)).toBe('12:34')
    expect(formatClock(3725)).toBe('1:02:05')
    expect(formatClock(-5)).toBe('00:00')
  })
})
