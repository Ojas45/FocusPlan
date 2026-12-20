import { afterEach, describe, expect, it, vi } from 'vitest'
import { expiresSoon, socketUrl } from './roomSocket'

function jwt(exp: number) {
  const payload = btoa(JSON.stringify({ sub: 'u1', exp })).replace(/=+$/, '')
  return `header.${payload}.signature`
}

describe('roomSocket', () => {
  afterEach(() => vi.unstubAllEnvs())

  it('connects to the API origin in production and to this origin (the proxy) in dev', () => {
    vi.stubEnv('VITE_API_URL', 'https://focusplan-api.onrender.com/')
    expect(socketUrl()).toBe('wss://focusplan-api.onrender.com/ws')
    vi.stubEnv('VITE_API_URL', '')
    expect(socketUrl()).toBe(`ws://${location.host}/ws`)
  })

  it('treats tokens close to expiry, or unreadable ones, as expiring', () => {
    const now = Date.parse('2027-03-01T09:00:00Z')
    expect(expiresSoon(jwt(now / 1000 + 600), 60, now)).toBe(false)
    expect(expiresSoon(jwt(now / 1000 + 30), 60, now)).toBe(true)
    expect(expiresSoon('not-a-jwt', 60, now)).toBe(true)
  })
})
