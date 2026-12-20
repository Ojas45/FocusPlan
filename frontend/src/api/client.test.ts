import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api, onSessionExpired } from './client'
import { tokenStore } from './tokenStore'

const OLD = { accessToken: 'old-access', refreshToken: 'old-refresh' }
const NEW_RESPONSE = {
  accessToken: 'new-access',
  tokenType: 'Bearer',
  expiresIn: 900,
  refreshToken: 'new-refresh',
  refreshTokenExpiresAt: '2027-01-08T00:00:00Z',
}

describe('api client', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    tokenStore.set(OLD)
  })

  afterEach(() => mock.restore())

  it('sends the access token as a bearer header', async () => {
    mock.onGet('/users/me').reply((config) => [200, { auth: config.headers?.Authorization }])

    const { data } = await api.get('/users/me')

    expect(data.auth).toBe('Bearer old-access')
  })

  it('refreshes once for concurrent 401s and retries each request with the new token', async () => {
    const refreshBodies: unknown[] = []
    mock.onPost('/auth/refresh').reply((config) => {
      refreshBodies.push(JSON.parse(config.data))
      return [200, NEW_RESPONSE]
    })
    mock.onGet(/\/(users\/me|tasks)/).reply((config) =>
      config.headers?.Authorization === 'Bearer new-access' ? [200, { url: config.url }] : [401, { status: 401 }],
    )

    const [a, b] = await Promise.all([api.get('/users/me'), api.get('/tasks')])

    expect(a.data.url).toBe('/users/me')
    expect(b.data.url).toBe('/tasks')
    expect(refreshBodies).toEqual([{ refreshToken: 'old-refresh' }])
    expect(tokenStore.get()).toEqual({ accessToken: 'new-access', refreshToken: 'new-refresh' })
  })

  it('ends the session when the refresh token is rejected', async () => {
    const expired = vi.fn()
    const unsubscribe = onSessionExpired(expired)
    mock.onGet('/users/me').reply(401)
    mock.onPost('/auth/refresh').reply(401)

    await expect(api.get('/users/me')).rejects.toMatchObject({ response: { status: 401 } })

    expect(expired).toHaveBeenCalledOnce()
    expect(tokenStore.get()).toBeNull()
    unsubscribe()
  })

  it('keeps the session when refresh fails for a network reason', async () => {
    const expired = vi.fn()
    const unsubscribe = onSessionExpired(expired)
    mock.onGet('/users/me').reply(401)
    mock.onPost('/auth/refresh').networkError()

    await expect(api.get('/users/me')).rejects.toThrow()

    expect(expired).not.toHaveBeenCalled()
    expect(tokenStore.get()).toEqual(OLD)
    unsubscribe()
  })

  it('does not try to refresh when login itself returns 401', async () => {
    const refresh = vi.fn(() => [200, NEW_RESPONSE] as [number, unknown])
    mock.onPost('/auth/refresh').reply(refresh)
    mock.onPost('/auth/login').reply(401, { detail: 'Invalid email or password' })

    await expect(api.post('/auth/login', {})).rejects.toMatchObject({ response: { status: 401 } })

    expect(refresh).not.toHaveBeenCalled()
  })

  it('reuses tokens another tab already refreshed instead of spending the refresh token again', async () => {
    const refresh = vi.fn(() => [200, NEW_RESPONSE] as [number, unknown])
    mock.onPost('/auth/refresh').reply(refresh)
    mock.onGet('/users/me').replyOnce(() => {
      // While this request was in flight, another tab rotated the tokens.
      tokenStore.set({ accessToken: 'other-tab-access', refreshToken: 'other-tab-refresh' })
      return [401]
    })
    mock.onGet('/users/me').reply((config) => [200, { auth: config.headers?.Authorization }])

    const { data } = await api.get('/users/me')

    expect(data.auth).toBe('Bearer other-tab-access')
    expect(refresh).not.toHaveBeenCalled()
  })
})
