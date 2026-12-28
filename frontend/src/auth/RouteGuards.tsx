import { Navigate, Outlet, useLocation, type Location } from 'react-router'
import { useEffect, useState } from 'react'
import { FullPageSpinner } from '../components/Spinner'
import { useAuth } from './authContext'

const SLOW_MS = 5000

/** Checking who's logged in. Explains itself if that takes a while: the free server sleeps when nobody uses it. */
function RestoringSession() {
  const [slow, setSlow] = useState(false)
  useEffect(() => {
    const id = window.setTimeout(() => setSlow(true), SLOW_MS)
    return () => window.clearTimeout(id)
  }, [])
  return (
    <FullPageSpinner>
      {slow && 'Waking up the server. This can take a couple of minutes. You’re still logged in.'}
    </FullPageSpinner>
  )
}

/** Only for logged-in users; everyone else goes to /login and comes back afterwards. */
export function RequireAuth() {
  const { status } = useAuth()
  const location = useLocation()
  if (status === 'loading') return <RestoringSession />
  if (status === 'anonymous') return <Navigate to="/login" replace state={{ from: location }} />
  return <Outlet />
}

/** Login and signup: logged-in users skip straight to the app. */
export function RedirectIfAuthenticated() {
  const { status } = useAuth()
  const location = useLocation()
  if (status === 'loading') return <RestoringSession />
  if (status === 'authenticated') return <Navigate to={returnPath(location)} replace />
  return <Outlet />
}

function returnPath(location: Location): string {
  const from = (location.state as { from?: Location } | null)?.from
  return from ? `${from.pathname}${from.search}${from.hash}` : '/today'
}
