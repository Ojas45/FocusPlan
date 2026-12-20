import { Navigate, Outlet, useLocation, type Location } from 'react-router'
import { FullPageSpinner } from '../components/Spinner'
import { useAuth } from './authContext'

/** Only for logged-in users; everyone else goes to /login and comes back afterwards. */
export function RequireAuth() {
  const { status } = useAuth()
  const location = useLocation()
  if (status === 'loading') return <FullPageSpinner />
  if (status === 'anonymous') return <Navigate to="/login" replace state={{ from: location }} />
  return <Outlet />
}

/** Login and signup: logged-in users skip straight to the app. */
export function RedirectIfAuthenticated() {
  const { status } = useAuth()
  const location = useLocation()
  if (status === 'loading') return <FullPageSpinner />
  if (status === 'authenticated') return <Navigate to={returnPath(location)} replace />
  return <Outlet />
}

function returnPath(location: Location): string {
  const from = (location.state as { from?: Location } | null)?.from
  return from ? `${from.pathname}${from.search}${from.hash}` : '/today'
}
