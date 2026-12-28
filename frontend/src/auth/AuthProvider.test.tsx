import { act, render, screen, waitFor } from '@testing-library/react'
import MockAdapter from 'axios-mock-adapter'
import { useEffect } from 'react'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../api/client'
import { tokenStore } from '../api/tokenStore'
import { AuthProvider } from './AuthProvider'
import { useAuth, type AuthContextValue } from './authContext'

const latest: { current: AuthContextValue | null } = { current: null }
function Probe() {
  const value = useAuth()
  useEffect(() => {
    latest.current = value
  })
  return <p>{value.status}</p>
}
const auth = new Proxy({} as AuthContextValue, { get: (_, key) => latest.current![key as keyof AuthContextValue] })

describe('AuthProvider', () => {
  let mock: MockAdapter
  beforeEach(() => {
    mock = new MockAdapter(api)
    tokenStore.set({ accessToken: 'a', refreshToken: 'r' })
    mock.onGet('/users/me').reply(200, { id: 'u1', email: 'ada@example.com', timezone: 'UTC', createdAt: '' })
  })
  afterEach(() => mock.restore())

  it('signs out with a notice after deleting the account', async () => {
    mock.onDelete('/users/me').reply(204)
    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    )
    await screen.findByText('authenticated')
    await act(() => auth.deleteAccount({ password: 'pw' }))
    expect(JSON.parse(mock.history.delete[0].data)).toEqual({ password: 'pw' })
    await waitFor(() => expect(auth.status).toBe('anonymous'))
    expect(tokenStore.get()).toBeNull()
    expect(auth.notice).toBe('Your account and all of its data have been deleted.')
  })

  it('keeps the session and retries while the server is waking up', async () => {
    mock.reset()
    mock.onGet('/users/me').networkErrorOnce().onGet('/users/me').replyOnce(502)
    mock.onGet('/users/me').reply(200, { id: 'u1', email: 'ada@example.com', timezone: 'UTC', createdAt: '' })
    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    )
    await waitFor(() => expect(mock.history.get).toHaveLength(1))
    expect(auth.status).toBe('loading')
    await screen.findByText('authenticated', {}, { timeout: 8000 })
    expect(tokenStore.get()).toEqual({ accessToken: 'a', refreshToken: 'r' })
  }, 10_000)

  it('says the session expired when the server refuses it', async () => {
    mock.reset()
    mock.onGet('/users/me').reply(401)
    mock.onPost('/auth/refresh').reply(401)
    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    )
    await screen.findByText('anonymous')
    await waitFor(() => expect(auth.notice).toBe('Your session has expired. Please log in again.'))
  })

  it('stays signed in when deletion fails', async () => {
    mock.onDelete('/users/me').reply(400, { status: 400, detail: "That password isn't right" })
    render(
      <AuthProvider>
        <Probe />
      </AuthProvider>,
    )
    await screen.findByText('authenticated')
    await expect(auth.deleteAccount({ password: 'nope' })).rejects.toThrow()
    expect(auth.status).toBe('authenticated')
    expect(tokenStore.get()).not.toBeNull()
  })
})
