import { describe, expect, it } from 'vitest'
import { localDateOf, minutesBetween, zonedToIso } from './zonedTime'

describe('zonedToIso', () => {
  it('reads the wall clock in the given zone, not the browser’s', () => {
    expect(zonedToIso('2027-03-01', '09:00', 'Asia/Kolkata')).toBe('2027-03-01T03:30:00.000Z')
    expect(zonedToIso('2027-07-01', '09:00', 'America/New_York')).toBe('2027-07-01T13:00:00.000Z')
    expect(zonedToIso('2027-01-01', '00:00', 'UTC')).toBe('2027-01-01T00:00:00.000Z')
  })

  it('moves a time skipped by daylight saving past the gap', () => {
    // Berlin skips 02:00-03:00 on 2027-03-28; 02:30 doesn't exist and becomes 03:30 local (01:30Z).
    expect(zonedToIso('2027-03-28', '02:30', 'Europe/Berlin')).toBe('2027-03-28T01:30:00.000Z')
  })

  it('handles both sides of a fall-back change', () => {
    expect(zonedToIso('2027-10-31', '09:00', 'Europe/Berlin')).toBe('2027-10-31T08:00:00.000Z')
    expect(zonedToIso('2027-10-30', '09:00', 'Europe/Berlin')).toBe('2027-10-30T07:00:00.000Z')
  })
})

describe('localDateOf', () => {
  it('gives the day in the user’s zone', () => {
    expect(localDateOf('2027-03-01T23:30:00Z', 'Asia/Tokyo')).toBe('2027-03-02')
    expect(localDateOf('2027-03-01T23:30:00Z', 'UTC')).toBe('2027-03-01')
  })
})

describe('minutesBetween', () => {
  it('counts whole minutes', () => {
    expect(minutesBetween('2027-03-01T09:00:00Z', '2027-03-01T10:30:00Z')).toBe(90)
  })
})
