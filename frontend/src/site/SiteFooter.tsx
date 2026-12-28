import { Link } from 'react-router'
import { Logo } from '../components/Logo'
import styles from './SiteFooter.module.css'

const YEAR = new Date().getFullYear()
/** Optional public contact address, set at build time. */
const CONTACT = import.meta.env.VITE_CONTACT_EMAIL

/** The footer of the public pages. Section links are plain links, so they work from any of them. */
export function SiteFooter() {
  return (
    <footer className={styles.footer}>
      <div className={styles.inner}>
        <div className={styles.about}>
          <Logo />
          <p>A day planner with a focus timer, for people whose lists are longer than their days.</p>
        </div>
        <nav aria-labelledby="footer-product">
          <h2 id="footer-product">Product</h2>
          <ul>
            <li>
              <a href="/#how">How it works</a>
            </li>
            <li>
              <a href="/#features">Features</a>
            </li>
            <li>
              <a href="/#connections">Calendars and Telegram</a>
            </li>
            <li>
              <a href="/#questions">Common questions</a>
            </li>
          </ul>
        </nav>
        <nav aria-labelledby="footer-account">
          <h2 id="footer-account">Account</h2>
          <ul>
            <li>
              <Link to="/signup">Create account</Link>
            </li>
            <li>
              <Link to="/login">Log in</Link>
            </li>
            <li>
              <Link to="/reset-password">Reset password</Link>
            </li>
          </ul>
        </nav>
        <nav aria-labelledby="footer-legal">
          <h2 id="footer-legal">Legal</h2>
          <ul>
            <li>
              <Link to="/privacy">Privacy</Link>
            </li>
            <li>
              <Link to="/terms">Terms</Link>
            </li>
            {CONTACT && (
              <li>
                <a href={`mailto:${CONTACT}`}>Contact</a>
              </li>
            )}
          </ul>
        </nav>
        <p className={styles.copyright}>© {YEAR} FocusPlan</p>
      </div>
    </footer>
  )
}
