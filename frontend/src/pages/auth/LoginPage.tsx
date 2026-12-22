import { useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation } from 'react-router'
import { describeError } from '../../api/errors'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Field'
import { AuthLayout } from './AuthLayout'
import { GoogleButton } from './GoogleButton'
import styles from './form.module.css'

export function LoginPage() {
  const { login, notice, pendingConfirmation } = useAuth()
  const location = useLocation()
  // One left over from before this page opened doesn't count: the user came back to change something.
  const [earlier] = useState(pendingConfirmation)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    setSubmitting(true)
    try {
      // On success the route guard sends the user on to where they were going.
      await login({ email: email.trim(), password })
    } catch (err) {
      setError(describeError(err).message || 'Check your email and password.')
      setSubmitting(false)
    }
  }

  if (pendingConfirmation && pendingConfirmation !== earlier) {
    return <Navigate to="/confirm-email" replace state={location.state} />
  }

  return (
    <AuthLayout
      title="Welcome back"
      subtitle="Log in to plan your day and protect your focus."
      footer={
        <>
          New to FocusPlan?{' '}
          <Link to="/signup" state={location.state}>
            Create an account
          </Link>
        </>
      }
    >
      <form className={styles.form} onSubmit={handleSubmit} noValidate>
        {error ? <Alert>{error}</Alert> : notice ? <Alert tone="info">{notice}</Alert> : null}
        <TextField
          label="Email"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          required
          autoFocus
        />
        <TextField
          label="Password"
          type="password"
          autoComplete="current-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          required
        />
        <Button type="submit" block loading={submitting} className={styles.submit} disabled={!email || !password}>
          Log in
        </Button>
        <p className={styles.legal}>
          <Link to="/reset-password" state={location.state}>
            Forgot your password?
          </Link>
        </p>
      </form>
      <GoogleButton onError={setError} />
    </AuthLayout>
  )
}
