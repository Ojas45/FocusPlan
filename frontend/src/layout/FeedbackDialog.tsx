import { useState, type FormEvent } from 'react'
import { describeError } from '../api/errors'
import { feedbackApi, type FeedbackKind } from '../api/feedback'
import { useAuth } from '../auth/authContext'
import { Alert } from '../components/Alert'
import { Button } from '../components/Button'
import { Dialog } from '../components/Dialog'
import styles from './FeedbackDialog.module.css'

const KINDS: { value: FeedbackKind; label: string; prompt: string }[] = [
  { value: 'IDEA', label: 'An idea', prompt: 'What would make FocusPlan better for you?' },
  { value: 'PROBLEM', label: 'A problem', prompt: 'What did you do, and what went wrong?' },
  { value: 'OTHER', label: 'Something else', prompt: 'What’s on your mind?' },
]

/** Only the section ("/rooms"): the rest of an address can hold ids and invite codes. */
function sectionOf(pathname: string): string {
  return `/${pathname.split('/')[1]}`
}

export function FeedbackDialog({ pathname, onClose }: { pathname: string; onClose: () => void }) {
  const { user } = useAuth()
  const [kind, setKind] = useState<FeedbackKind>('IDEA')
  const [message, setMessage] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [sending, setSending] = useState(false)
  const [sent, setSent] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!message.trim()) {
      setError('Write a few words first.')
      return
    }
    setSending(true)
    setError(null)
    try {
      await feedbackApi.send(kind, message.trim(), sectionOf(pathname))
      setSent(true)
    } catch (err) {
      const info = describeError(err)
      setError(info.message || info.fieldErrors.message || 'That couldn’t be sent. Please try again.')
    } finally {
      setSending(false)
    }
  }

  if (sent) {
    return (
      <Dialog title="Thank you" onClose={onClose}>
        <div className={styles.form}>
          <p role="status">Your feedback was sent. If it needs an answer, we’ll write to {user?.email}.</p>
          <div className={styles.actions}>
            <Button autoFocus onClick={onClose}>
              Done
            </Button>
          </div>
        </div>
      </Dialog>
    )
  }

  return (
    <Dialog title="Send feedback" onClose={onClose}>
      <form className={styles.form} onSubmit={submit} noValidate>
        {error && <Alert>{error}</Alert>}
        <fieldset className={styles.kinds}>
          <legend className={styles.label}>What is it?</legend>
          {KINDS.map((k) => (
            <label key={k.value} className={styles.kind}>
              <input type="radio" name="feedback-kind" checked={kind === k.value} onChange={() => setKind(k.value)} />
              <span>{k.label}</span>
            </label>
          ))}
        </fieldset>
        <div className={styles.message}>
          <label htmlFor="feedback-message" className={styles.label}>
            Your message
          </label>
          <textarea
            id="feedback-message"
            className={styles.textarea}
            value={message}
            onChange={(e) => setMessage(e.target.value)}
            placeholder={KINDS.find((k) => k.value === kind)!.prompt}
            aria-describedby="feedback-note"
            rows={5}
            maxLength={2000}
          />
          <p id="feedback-note" className={styles.note}>
            Sent with your email address, so we can answer, and the name of the page you’re on.
          </p>
        </div>
        <div className={styles.actions}>
          <Button type="button" variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" loading={sending}>
            Send feedback
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
