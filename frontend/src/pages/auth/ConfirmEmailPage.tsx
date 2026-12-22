import { useCallback, useEffect, useRef, useState } from 'react'
import { Link, Navigate, useLocation } from 'react-router'
import { describeError } from '../../api/errors'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { AuthLayout } from './AuthLayout'
import styles from './form.module.css'

const RESEND_SECONDS = 60
const CHECK_MS = 5000

/** Waits for the link in the confirmation email to be opened, here or on another device, then logs in. */
export function ConfirmEmailPage() {
  const { pendingConfirmation: pending, checkConfirmation, resendConfirmation } = useAuth()
  const location = useLocation()
  const [error, setError] = useState<string | null>(null)
  const [info, setInfo] = useState<string | null>(null)
  const [busy, setBusy] = useState<'check' | 'resend' | null>(null)
  const [wait, setWait] = useState(pending?.emailSent ? RESEND_SECONDS : 0)
  const checking = useRef(false)

  /** On success the route guard sends the user on. */
  const check = useCallback(async () => {
    if (checking.current) return true
    checking.current = true
    try {
      return await checkConfirmation()
    } finally {
      checking.current = false
    }
  }, [checkConfirmation])

  useEffect(() => {
    if (!pending) return
    let stopped = false
    const id = window.setInterval(() => {
      if (stopped || document.visibilityState !== 'visible') return
      check().catch((err) => {
        // Say it once rather than every few seconds; the button still works.
        stopped = true
        setError(describeError(err).message)
      })
    }, CHECK_MS)
    return () => {
      stopped = true
      window.clearInterval(id)
    }
  }, [pending, check])

  useEffect(() => {
    if (wait === 0) return
    const id = window.setTimeout(() => setWait(wait - 1), 1000)
    return () => window.clearTimeout(id)
  }, [wait])

  // After a reload we no longer know who's waiting; logging in brings them back here.
  if (!pending) return <Navigate to="/login" replace state={location.state} />

  async function run(what: 'check' | 'resend', action: () => Promise<void>) {
    setError(null)
    setInfo(null)
    setBusy(what)
    try {
      await action()
    } catch (err) {
      setError(describeError(err).message)
    } finally {
      setBusy(null)
    }
  }

  return (
    <AuthLayout
      title="Confirm your email"
      subtitle={
        pending.emailSent
          ? `We sent a link to ${pending.email}. Open it, then come back here.`
          : `${pending.email} isn’t confirmed yet. Open the link we sent you, or get a new one.`
      }
      footer={
        <>
          Wrong address?{' '}
          <Link to="/signup" state={location.state}>
            Sign up again
          </Link>
        </>
      }
    >
      <div className={styles.form}>
        {error ? <Alert>{error}</Alert> : info ? <Alert tone="info">{info}</Alert> : null}
        <Button
          block
          loading={busy === 'check'}
          disabled={busy !== null}
          onClick={() =>
            void run('check', async () => {
              if (!(await check())) setInfo('Not confirmed yet. Open the link in the email first.')
            })
          }
        >
          I’ve confirmed it
        </Button>
        <Button
          variant="ghost"
          block
          loading={busy === 'resend'}
          disabled={busy !== null || wait > 0}
          onClick={() =>
            void run('resend', async () => {
              await resendConfirmation()
              setInfo('New link sent.')
              setWait(RESEND_SECONDS)
            })
          }
        >
          {wait > 0 ? `Send a new link in ${wait}s` : 'Send a new link'}
        </Button>
        <p className={styles.legal}>Not there? Check your spam folder.</p>
      </div>
    </AuthLayout>
  )
}
