import { useEffect, useState } from 'react'
import { Link } from 'react-router'
import { buttonClass } from '../components/buttonStyles'
import { CloseIcon, MenuIcon } from '../components/icons'
import { Logo } from '../components/Logo'
import { ThemeToggle } from '../components/ThemeToggle'
import styles from './SiteHeader.module.css'

const SECTIONS = [
  { href: '#how', label: 'How it works' },
  { href: '#features', label: 'Features' },
  { href: '#connections', label: 'Connections' },
  { href: '#questions', label: 'Questions' },
]

/** The landing page's header: stays at the top, and folds its links into a menu on small screens. */
export function SiteHeader() {
  const [open, setOpen] = useState(false)

  useEffect(() => {
    if (!open) return
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false)
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open])

  return (
    <header className={styles.bar}>
      <div className={styles.inner}>
        <Logo />
        <nav id="site-menu" className={styles.sections} aria-label="On this page" data-open={open || undefined}>
          {SECTIONS.map((s) => (
            <a key={s.href} href={s.href} onClick={() => setOpen(false)}>
              {s.label}
            </a>
          ))}
        </nav>
        <nav className={styles.account} aria-label="Account">
          <span className={styles.theme}>
            <ThemeToggle compact />
          </span>
          <Link to="/login" className={styles.login}>
            Log in
          </Link>
          <Link to="/signup" className={buttonClass('primary', styles.signup)}>
            Create account
          </Link>
          <button
            type="button"
            className={styles.menu}
            aria-label={open ? 'Close menu' : 'Open menu'}
            aria-expanded={open}
            aria-controls="site-menu"
            onClick={() => setOpen(!open)}
          >
            {open ? <CloseIcon /> : <MenuIcon />}
          </button>
        </nav>
      </div>
      <span className={styles.progress} aria-hidden="true" />
    </header>
  )
}
