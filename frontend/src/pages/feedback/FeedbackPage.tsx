import { useEffect, useState } from 'react'
import { describeError } from '../../api/errors'
import { feedbackApi, type Feedback, type FeedbackKind } from '../../api/feedback'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Spinner } from '../../components/Spinner'
import { NAV_ITEMS } from '../../layout/navigation'
import { formatDay } from '../../lib/dates'
import { formatTimeIn, localDateOf } from '../../lib/zonedTime'
import { PageHeader } from '../app/PageHeader'
import { NotFoundPage } from '../NotFoundPage'
import styles from './FeedbackPage.module.css'

const KIND_LABELS: Record<FeedbackKind, string> = { IDEA: 'Idea', PROBLEM: 'Problem', OTHER: 'Other' }

/** What people sent with the Feedback button. Only the site's owner gets here; the server checks too. */
export function FeedbackPage() {
  const { user } = useAuth()
  return user?.owner ? <Inbox timezone={user.timezone} /> : <NotFoundPage />
}

function Inbox({ timezone }: { timezone: string }) {
  const [items, setItems] = useState<Feedback[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    feedbackApi
      .inbox()
      .then(setItems)
      .catch((e) => setError(describeError(e).message))
  }, [])

  return (
    <div className={styles.page}>
      <PageHeader title="Feedback" subtitle="What people sent from the app, newest first. Only you can see this page." />
      {error && <Alert>{error}</Alert>}
      {items === null && !error && <Spinner label="Loading feedback" />}
      {items?.length === 0 && <p className={styles.empty}>Nothing yet. Messages sent with “Send feedback” show up here.</p>}
      {items && items.length > 0 && (
        <ul className={styles.list}>
          {items.map((f) => (
            <li key={f.id}>
              <p className={styles.meta}>
                <span className={styles.kind} data-kind={f.kind}>
                  {KIND_LABELS[f.kind]}
                </span>
                <time dateTime={f.createdAt}>
                  {formatDay(localDateOf(f.createdAt, timezone), { day: 'numeric', month: 'short', year: 'numeric' })},{' '}
                  {formatTimeIn(f.createdAt, timezone)}
                </time>
                {f.page && <span>from {NAV_ITEMS.find((n) => n.to === f.page)?.label ?? f.page}</span>}
              </p>
              <p className={styles.message}>{f.message}</p>
              <a href={`mailto:${f.email}?subject=${encodeURIComponent('Your FocusPlan feedback')}`}>Reply to {f.email}</a>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}
