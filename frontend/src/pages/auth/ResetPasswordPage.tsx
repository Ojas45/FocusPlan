import { useEffect, useState, type FormEvent } from 'react'
import { Link, useLocation } from 'react-router'
import { describeError } from '../../api/errors'
import { useAuth } from '../../auth/authContext'
import { getFirebase } from '../../auth/getFirebase'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Field'
import { AuthLayout } from './AuthLayout'
import styles from './form.module.css'

export function ResetPasswordPage() {
  const { sendPasswordReset } = useAuth()
  const location = useLocation()
  const [email, setEmail] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [sent, setSent] = useState(false)
  const [busy, setBusy] = useState(false)
  const [available, setAvailable] = useState(true)

  useEffect(() => {
    let cancelled = false
    getFirebase()
      .then((firebase) => !cancelled && setAvailable(firebase !== null))
      .catch(() => {
        // Sending reports the error.
      })
    return () => {
      cancelled = true
    }
  }, [])

  async function submit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setBusy(true)
    try {
      await sendPasswordReset(email.trim())
      setSent(true)
    } catch (err) {
      setError(describeError(err).message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <AuthLayout
      title="Reset your password"
      subtitle="We’ll email you a link to choose a new one."
      footer={
        <Link to="/login" state={location.state}>
          Back to log in
        </Link>
      }
    >
      {!available ? (
        <Alert tone="info">Password reset isn’t available yet.</Alert>
      ) : sent ? (
        <Alert tone="info">
          If {email.trim()} has a password we can reset, a link is on its way. Check your spam folder too. Nothing after a few
          minutes? Accounts made before email confirmation can’t be reset this way: with a Gmail address, use “Continue with
          Google” instead and you’ll keep your data.
        </Alert>
      ) : (
        <form className={styles.form} onSubmit={submit} noValidate>
          {error && <Alert>{error}</Alert>}
          <TextField label="Email" type="email" autoComplete="email" value={email} onChange={(e) => setEmail(e.target.value)} autoFocus />
          <Button type="submit" block loading={busy} disabled={!email.trim()}>
            Send reset link
          </Button>
        </form>
      )}
    </AuthLayout>
  )
}
