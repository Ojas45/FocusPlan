import { useCallback, useEffect, useState } from 'react'
import { NavLink, Outlet, useLocation } from 'react-router'
import { useAuth } from '../auth/authContext'
import { CloseIcon, FeedbackIcon, InboxIcon, LogoutIcon, MenuIcon } from '../components/icons'
import { Logo } from '../components/Logo'
import { TempoMark } from '../components/TempoMark'
import { ThemeToggle } from '../components/ThemeToggle'
import { AssistantPanel } from './AssistantPanel'
import { FeedbackDialog } from './FeedbackDialog'
import { NAV_ITEMS } from './navigation'
import styles from './AppShell.module.css'

export function AppShell() {
  const { user, logout } = useAuth()
  const [menuOpen, setMenuOpen] = useState(false)
  const [loggingOut, setLoggingOut] = useState(false)
  const [assistantOpen, setAssistantOpen] = useState(false)
  const [feedbackOpen, setFeedbackOpen] = useState(false)
  const closeAssistant = useCallback(() => setAssistantOpen(false), [])
  const { pathname } = useLocation()

  useEffect(() => {
    if (!menuOpen) return
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setMenuOpen(false)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [menuOpen])

  async function handleLogout() {
    setLoggingOut(true)
    try {
      await logout()
    } finally {
      setLoggingOut(false)
    }
  }

  return (
    <div className={styles.shell}>
      <header className={styles.topbar}>
        <button
          type="button"
          className={styles.iconButton}
          aria-label="Open navigation"
          aria-expanded={menuOpen}
          aria-controls="sidebar"
          onClick={() => setMenuOpen(true)}
        >
          <MenuIcon />
        </button>
        <Logo />
        <button
          type="button"
          className={`${styles.iconButton} ${styles.topbarAssistant}`}
          aria-label="Open Tempo, the AI assistant"
          aria-expanded={assistantOpen}
          aria-controls="assistant"
          onClick={() => setAssistantOpen(true)}
        >
          <TempoMark size="sm" />
        </button>
      </header>

      {menuOpen && <div className={styles.scrim} onClick={() => setMenuOpen(false)} aria-hidden="true" />}

      <aside id="sidebar" className={styles.sidebar} data-open={menuOpen}>
        <div className={styles.brand}>
          <Logo />
          <button
            type="button"
            className={`${styles.iconButton} ${styles.closeButton}`}
            aria-label="Close navigation"
            onClick={() => setMenuOpen(false)}
          >
            <CloseIcon />
          </button>
        </div>

        <nav className={styles.nav} aria-label="Main">
          {NAV_ITEMS.map(({ to, label, Icon }) => (
            <NavLink key={to} to={to} onClick={() => setMenuOpen(false)} className={({ isActive }) => `${styles.navLink} ${isActive ? styles.active : ''}`}>
              <Icon />
              {label}
            </NavLink>
          ))}
          {user?.owner && (
            <NavLink to="/feedback" onClick={() => setMenuOpen(false)} className={({ isActive }) => `${styles.navLink} ${isActive ? styles.active : ''}`}>
              <InboxIcon />
              Feedback inbox
            </NavLink>
          )}
        </nav>

        <button
          type="button"
          className={`${styles.navLink} ${styles.assistantButton} ${assistantOpen ? styles.active : ''}`}
          aria-expanded={assistantOpen}
          aria-controls="assistant"
          onClick={() => {
            setMenuOpen(false)
            setAssistantOpen((o) => !o)
          }}
        >
          <TempoMark size="sm" />
          Tempo
          <span className={styles.badge}>AI</span>
        </button>

        <div className={styles.footer}>
          <button
            type="button"
            className={`${styles.navLink} ${styles.feedbackButton}`}
            onClick={() => {
              setMenuOpen(false)
              setFeedbackOpen(true)
            }}
          >
            <FeedbackIcon />
            Send feedback
          </button>
          <ThemeToggle />
          <div className={styles.account}>
            <div className={styles.avatar} aria-hidden="true">
              {user?.email.charAt(0).toUpperCase()}
            </div>
            <div className={styles.accountText}>
              <span className={styles.email} title={user?.email}>
                {user?.email}
              </span>
              <span className={styles.timezone}>{user?.timezone.replaceAll('_', ' ')}</span>
            </div>
            <button
              type="button"
              className={styles.iconButton}
              onClick={handleLogout}
              disabled={loggingOut}
              aria-label="Log out"
              title="Log out"
            >
              <LogoutIcon />
            </button>
          </div>
        </div>
      </aside>

      <main className={styles.main}>
        {/* Keyed by path so each page plays its entrance when you navigate to it. */}
        <div key={pathname} className={styles.page}>
          <Outlet />
        </div>
      </main>

      {feedbackOpen && <FeedbackDialog pathname={pathname} onClose={() => setFeedbackOpen(false)} />}
      <AssistantPanel open={assistantOpen} onClose={closeAssistant} />
    </div>
  )
}
