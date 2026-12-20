import { describe, expect, it } from 'vitest'
import { describeMinutes, parseMinutes } from './minutes'

describe('parseMinutes', () => {
  it.each([
    ['40', 40],
    [' 7 ', 7],
    ['1:30', 90],
    ['2h', 120],
    ['1h 20', 80],
    ['1h20m', 80],
    ['1 h 5 m', 65],
    ['45m', 45],
    ['45 min', 45],
  ])('reads %j as %d minutes', (text, minutes) => {
    expect(parseMinutes(text, 1440)).toBe(minutes)
  })

  it.each(['', '0', '-5', '2.5', 'abc', '1:75', '241'])('rejects %j', (text) => {
    expect(parseMinutes(text, 240)).toBeNull()
  })
})

describe('describeMinutes', () => {
  it('uses hours when it can', () => {
    expect(describeMinutes(40)).toBe('40 min')
    expect(describeMinutes(120)).toBe('2 h')
    expect(describeMinutes(95)).toBe('1 h 35 min')
  })
})
