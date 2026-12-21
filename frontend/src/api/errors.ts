import axios from 'axios'

/** RFC 9457 problem JSON, as returned by every backend error. */
type ProblemDetail = {
  status?: number
  detail?: string
  errors?: { field: string; message: string }[]
}

export type ApiErrorInfo = {
  message: string
  fieldErrors: Record<string, string>
}

const FALLBACK = 'Something went wrong. Please try again.'

export function describeError(error: unknown): ApiErrorInfo {
  if (!axios.isAxiosError(error)) return { message: FALLBACK, fieldErrors: {} }
  const problem = (error.response?.data ?? {}) as ProblemDetail
  // No response at all, or the dev proxy / load balancer couldn't reach the API. A 502/503 from the API itself
  // (e.g. the AI provider failed) carries problem JSON with a message worth showing.
  const status = error.response?.status ?? 0
  const fromApi =
    (status === 502 || status === 503) && typeof problem === 'object' && typeof problem.detail === 'string' && problem.detail !== ''
  if (!error.response || ([502, 503, 504].includes(status) && !fromApi)) {
    return { message: "Can't reach FocusPlan. Check your connection and try again.", fieldErrors: {} }
  }

  const fieldErrors: Record<string, string> = {}
  for (const { field, message } of problem.errors ?? []) {
    fieldErrors[field] ??= message
  }
  const message =
    fromApi ? problem.detail : status >= 500 ? FALLBACK : problem.detail && problem.detail !== 'Validation failed' ? problem.detail : ''
  return { message: message || (Object.keys(fieldErrors).length ? '' : FALLBACK), fieldErrors }
}
