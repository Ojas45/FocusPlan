import { authApi } from '../api/auth'
import type { Firebase } from './firebase'

let loading: Promise<Firebase | null> | null = null

/** Firebase, loaded once and only on pages that sign people in. Null if the server doesn't use it. */
export function getFirebase(): Promise<Firebase | null> {
  loading ??= authApi
    .config()
    .then(async ({ firebase }) => (firebase ? (await import('./firebase')).connect(firebase) : null))
    .catch((error) => {
      loading = null // Try again next time.
      throw error
    })
  return loading
}
