import { Link } from 'react-router'
import { useAuth } from '../../auth/authContext'
import { Logo } from '../../components/Logo'
import { SiteFooter } from '../../site/SiteFooter'
import styles from './PrivacyPage.module.css'

const CONTACT = import.meta.env.VITE_CONTACT_EMAIL

/** Plain-language terms. Keep them true to how the app is run. */
export function TermsPage() {
  const { status } = useAuth()
  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <Link to="/" aria-label="FocusPlan home">
          <Logo />
        </Link>
        <Link to={status === 'authenticated' ? '/today' : '/'}>{status === 'authenticated' ? 'Back to the app' : 'Home'}</Link>
      </header>

      <main className={styles.content}>
        <h1>Terms of use</h1>
        <p className={styles.updated}>
          Last updated <time dateTime="2026-12-28">28 December 2026</time>
        </p>
        <p>
          FocusPlan is a small personal planning app. By using it you agree to these terms. If you don’t agree with them,
          please don’t use it.
        </p>

        <h2>Your account</h2>
        <p>
          Use an email address that’s yours, keep your password to yourself, and don’t share your account. You can delete it
          at any time in Settings.
        </p>

        <h2>Your content</h2>
        <p>
          What you write in FocusPlan stays yours. We use it only to run the app for you, as the{' '}
          <Link to="/privacy">privacy policy</Link> explains.
        </p>

        <h2>Fair use</h2>
        <ul>
          <li>Don’t try to break in, overload the service, or reach other people’s data.</li>
          <li>Don’t use rooms, invites or the assistant to harass anyone or to do anything illegal.</li>
          <li>Only connect calendars and chats you’re allowed to share.</li>
        </ul>
        <p>We may limit or close accounts that do these things.</p>

        <h2>The AI assistant</h2>
        <p>
          Tempo’s suggestions come from an AI service and can be wrong. Check them before you rely on them. Nothing in your
          plan changes until you apply it.
        </p>

        <h2>Availability</h2>
        <p>
          FocusPlan is free and provided as it is, without guarantees. It can be slow, change, or be unavailable, and features
          may be added or removed. Keep your own copy of anything you can’t afford to lose, and don’t rely on it for reminders
          where missing one would cause harm. As far as the law allows, we aren’t liable for losses that come from using it.
        </p>

        <h2>Changes</h2>
        <p>
          If these terms change, the date at the top changes too.
          {CONTACT && (
            <>
              {' '}
              Questions? Write to <a href={`mailto:${CONTACT}`}>{CONTACT}</a>.
            </>
          )}
        </p>
      </main>
      <SiteFooter />
    </div>
  )
}
