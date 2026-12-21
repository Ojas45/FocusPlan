import { AxiosError, type AxiosResponse } from 'axios'
import { describe, expect, it } from 'vitest'
import { describeError } from './errors'

function httpError(status: number, data: unknown) {
  return new AxiosError('fail', 'ERR', undefined, undefined, { status, data } as AxiosResponse)
}

describe('describeError', () => {
  it('maps validation errors to fields', () => {
    const info = describeError(
      httpError(400, { detail: 'Validation failed', errors: [{ field: 'timezone', message: 'must be a valid IANA time zone' }] }),
    )
    expect(info).toEqual({ message: '', fieldErrors: { timezone: 'must be a valid IANA time zone' } })
  })

  it('uses the server detail for client errors', () => {
    expect(describeError(httpError(409, { detail: 'An account with this email already exists' })).message).toBe(
      'An account with this email already exists',
    )
  })

  it('hides server error details', () => {
    expect(describeError(httpError(500, { detail: 'stack trace' })).message).toBe('Something went wrong. Please try again.')
  })

  it('explains network failures', () => {
    expect(describeError(new AxiosError('Network Error')).message).toMatch(/Can't reach FocusPlan/)
  })

  it('treats a gateway error (API down behind a proxy) as unreachable', () => {
    expect(describeError(httpError(502, '')).message).toMatch(/Can't reach FocusPlan/)
    expect(describeError(httpError(502, { detail: 'The AI service didn’t answer. Try again in a moment.' })).message)
      .toBe('The AI service didn’t answer. Try again in a moment.')
    expect(describeError(httpError(500, { detail: 'boom' })).message).toBe('Something went wrong. Please try again.')
  })
})
