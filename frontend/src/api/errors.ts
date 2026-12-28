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

/** Firebase's error codes, in our words. */
const FIREBASE_MESSAGES: Record<string, string> = {
  'auth/email-already-in-use': 'This email is already signed up. Log in, or reset your password if you didn’t set it.',
  'auth/invalid-credential': 'Invalid email or password',
  'auth/wrong-password': 'Invalid email or password',
  'auth/user-not-found': 'Invalid email or password',
  'auth/user-disabled': 'This account has been disabled.',
  'auth/invalid-email': 'Enter a valid email address.',
  'auth/weak-password': 'Choose a stronger password.',
  'auth/password-does-not-meet-requirements': 'Choose a stronger password.',
  'auth/too-many-requests': 'Too many attempts. Please wait a few minutes and try again.',
  'auth/network-request-failed': "Can't reach the sign-in service. Check your connection and try again.",
  'auth/popup-blocked': 'Your browser blocked the Google window. Allow pop-ups for this site and try again.',
  'auth/popup-closed-by-user': 'The Google window was closed before you finished.',
  'auth/cancelled-popup-request': 'The Google window was closed before you finished.',
  'auth/account-exists-with-different-credential': 'This email already signs in another way. Use your password instead.',
}

function firebaseCode(error: unknown): string | null {
  const code = (error as { code?: unknown } | null)?.code
  return typeof code === 'string' && code.startsWith('auth/') ? code : null
}

/** Our login refused the email and password. */
export function isUnauthorized(error: unknown): boolean {
  return axios.isAxiosError(error) && error.response?.status === 401
}

/** The server couldn't be reached or couldn't cope just now; the same request may work in a moment. */
export function isTemporary(error: unknown): boolean {
  if (!axios.isAxiosError(error)) return false
  const status = error.response?.status
  return status === undefined || status === 429 || status >= 500
}

export function describeError(error: unknown): ApiErrorInfo {
  const code = firebaseCode(error)
  if (code) return { message: FIREBASE_MESSAGES[code] ?? FALLBACK, fieldErrors: {} }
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
