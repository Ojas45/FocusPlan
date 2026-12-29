import { useEffect, useState, type FormEvent } from 'react'
import { Link } from 'react-router'
import { describeError } from '../../api/errors'
import { useAuth } from '../../auth/authContext'
import { getFirebase } from '../../auth/getFirebase'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { TextField } from '../../components/Field'
import { PageHeader } from '../app/PageHeader'
import { SoundSettings } from './SoundSettings'
import { VoiceSettings } from './VoiceSettings'
import styles from './SettingsPage.module.css'

export function SettingsPage() {
  const { user } = useAuth()
  const [deleting, setDeleting] = useState(false)
  const joined = user?.createdAt
    ? new Intl.DateTimeFormat(undefined, { day: 'numeric', month: 'long', year: 'numeric', timeZone: user.timezone }).format(
        new Date(user.createdAt),
      )
    : null

  return (
    <div className={styles.page}>
      <PageHeader title="Settings" />

      <section className={styles.section} aria-labelledby="account-heading">
        <h2 id="account-heading" className={styles.heading}>
          Account
        </h2>
        <dl className={styles.facts}>
          <div>
            <dt>Email</dt>
            <dd>{user?.email}</dd>
          </div>
          <div>
            <dt>Time zone</dt>
            <dd>{user?.timezone.replaceAll('_', ' ')}</dd>
          </div>
          {joined && (
            <div>
              <dt>Member since</dt>
              <dd>{joined}</dd>
            </div>
          )}
        </dl>
      </section>

      <SoundSettings />

      <VoiceSettings />

      <section className={styles.section} aria-labelledby="connections-heading">
        <h2 id="connections-heading" className={styles.heading}>
          Calendars and Telegram
        </h2>
        <p className={styles.text}>
          These have their own page now. <Link to="/connections">Open Connections</Link>
        </p>
      </section>

      <section className={styles.section} aria-labelledby="privacy-heading">
        <h2 id="privacy-heading" className={styles.heading}>
          Privacy
        </h2>
        <p className={styles.text}>
          FocusPlan stores your email, your time zone and what you plan and track here. No ads, no trackers.{' '}
          <Link to="/privacy">Read the privacy policy</Link>
        </p>
      </section>

      <section className={`${styles.section} ${styles.danger}`} aria-labelledby="delete-heading">
        <h2 id="delete-heading" className={styles.heading}>
          Delete account
        </h2>
        <p className={styles.text}>
          Permanently deletes your account with all your goals, tasks, time blocks and focus history. This can’t be
          undone.
        </p>
        <div>
          <Button variant="ghost" className={styles.deleteButton} onClick={() => setDeleting(true)}>
            Delete account
          </Button>
        </div>
      </section>

      {deleting && <DeleteAccountDialog email={user?.email ?? ''} offerGoogle={user?.hasPassword === false} onClose={() => setDeleting(false)} />}
    </div>
  )
}

function DeleteAccountDialog({ email, offerGoogle, onClose }: { email: string; offerGoogle: boolean; onClose: () => void }) {
  const { deleteAccount } = useAuth()
  // Load Firebase before it's needed: browsers block a Google window that opens too long after the click.
  useEffect(() => {
    if (offerGoogle) getFirebase().catch(() => {})
  }, [offerGoogle])
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  function submit(e: FormEvent) {
    e.preventDefault()
    if (password) void confirm({ password })
    else setError('Enter your password to confirm.')
  }

  async function confirm(proof: { password: string } | 'google') {
    setBusy(true)
    setError(null)
    try {
      // On success the app signs out and this dialog unmounts with the page.
      await deleteAccount(proof)
    } catch (err) {
      const info = describeError(err)
      setError(info.message || info.fieldErrors.password || 'Something went wrong. Please try again.')
      setBusy(false)
    }
  }

  return (
    <Dialog title="Delete your account?" onClose={onClose}>
      <form className={styles.form} onSubmit={submit} noValidate>
        <p className={styles.text}>
          This permanently deletes <strong>{email}</strong> and everything in it. You can sign up again later with the
          same email, but nothing will come back.
        </p>
        {error && <Alert>{error}</Alert>}
        <TextField
          label="Password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
        />
        {offerGoogle && (
          <p className={styles.text}>
            Do you sign in with Google?{' '}
            <button type="button" className={styles.linkButton} disabled={busy} onClick={() => void confirm('google')}>
              Confirm with Google and delete forever
            </button>
          </p>
        )}
        <div className={styles.actions}>
          <Button type="button" variant="ghost" onClick={onClose} disabled={busy}>
            Keep my account
          </Button>
          <Button type="submit" variant="danger" loading={busy}>
            Delete forever
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
