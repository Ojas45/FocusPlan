import { useState, type FormEvent } from 'react'
import { Link, Navigate, useLocation } from 'react-router'
import { describeError } from '../../api/errors'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { SelectField, TextField } from '../../components/Field'
import { detectTimezone, listTimezones } from '../../lib/timezones'
import { AuthLayout } from './AuthLayout'
import { GoogleButton } from './GoogleButton'
import styles from './form.module.css'

type Errors = Partial<Record<'email' | 'password' | 'timezone', string>>

const EMAIL_PATTERN = /^[^\s@]+@[^\s@]+\.[^\s@]+$/

function validate(email: string, password: string): Errors {
  const errors: Errors = {}
  if (!EMAIL_PATTERN.test(email.trim())) errors.email = 'Enter a valid email address.'
  if (password.length < 8) errors.password = 'Use at least 8 characters.'
  else if (new TextEncoder().encode(password).length > 72) errors.password = 'Use at most 72 characters.'
  return errors
}

export function SignupPage() {
  const { signup, pendingConfirmation } = useAuth()
  const location = useLocation()
  // One left over from before this page opened doesn't count: the user came back to change something.
  const [earlier] = useState(pendingConfirmation)
  const [timezones] = useState(listTimezones)
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [timezone, setTimezone] = useState(detectTimezone)
  const [fieldErrors, setFieldErrors] = useState<Errors>({})
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    setError(null)
    const errors = validate(email, password)
    setFieldErrors(errors)
    if (Object.keys(errors).length) return

    setSubmitting(true)
    try {
      await signup({ email: email.trim(), password, timezone })
    } catch (err) {
      const info = describeError(err)
      setFieldErrors(info.fieldErrors)
      setError(info.message || null)
      setSubmitting(false)
    }
  }

  if (pendingConfirmation && pendingConfirmation !== earlier) {
    return <Navigate to="/confirm-email" replace state={location.state} />
  }

  return (
    <AuthLayout
      title="Create your account"
      subtitle="Plan your days, guard your focus, see your progress."
      footer={
        <>
          Already have an account?{' '}
          <Link to="/login" state={location.state}>
            Log in
          </Link>
        </>
      }
    >
      <form className={styles.form} onSubmit={handleSubmit} noValidate>
        {error && <Alert>{error}</Alert>}
        <TextField
          label="Email"
          type="email"
          autoComplete="email"
          value={email}
          onChange={(e) => setEmail(e.target.value)}
          error={fieldErrors.email}
          required
          autoFocus
        />
        <TextField
          label="Password"
          type="password"
          autoComplete="new-password"
          value={password}
          onChange={(e) => setPassword(e.target.value)}
          error={fieldErrors.password}
          hint="At least 8 characters."
          required
        />
        <SelectField
          label="Time zone"
          value={timezone}
          onChange={(e) => setTimezone(e.target.value)}
          error={fieldErrors.timezone}
          hint="Used to start your day and schedule at the right local time."
        >
          {timezones.map((zone) => (
            <option key={zone} value={zone}>
              {zone.replaceAll('_', ' ')}
            </option>
          ))}
        </SelectField>
        <Button type="submit" block loading={submitting} className={styles.submit}>
          Create account
        </Button>
        <p className={styles.legal}>
          See how your data is handled in the <Link to="/privacy">privacy policy</Link>.
        </p>
      </form>
      <GoogleButton onError={setError} />
    </AuthLayout>
  )
}
