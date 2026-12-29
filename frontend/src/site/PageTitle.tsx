import { useEffect } from 'react'
import { useLocation } from 'react-router'
import { NAV_ITEMS } from '../layout/navigation'

const TITLES: Record<string, string> = {
  '/login': 'Log in',
  '/signup': 'Create account',
  '/confirm-email': 'Confirm your email',
  '/reset-password': 'Reset password',
  '/privacy': 'Privacy policy',
  '/terms': 'Terms of use',
  '/feedback': 'Feedback inbox',
  '/planner/breakdown': 'Break down a goal',
}

/** Names the browser tab after the page, so several FocusPlan tabs can be told apart. */
export function PageTitle() {
  const { pathname } = useLocation()
  useEffect(() => {
    const name = TITLES[pathname] ?? NAV_ITEMS.find((n) => pathname === n.to || pathname.startsWith(`${n.to}/`))?.label
    document.title = name ? `${name} | FocusPlan` : 'FocusPlan: plan your day, then do it'
  }, [pathname])
  return null
}
