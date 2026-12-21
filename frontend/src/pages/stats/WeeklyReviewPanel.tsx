import { useEffect, useState } from 'react'
import { aiApi, type AiStatus, type WeeklyReview } from '../../api/ai'
import { describeError } from '../../api/errors'
import { scheduleApi, type PlannerSettings } from '../../api/schedule'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { addDays, formatDay } from '../../lib/dates'
import styles from './WeeklyReviewPanel.module.css'

function weekRange(start: string): string {
  return `${formatDay(start, { day: 'numeric', month: 'short' })} – ${formatDay(addDays(start, 6), { day: 'numeric', month: 'short' })}`
}

/** The latest AI weekly review, a button to write one now, and the Sunday opt-in. */
export function WeeklyReviewPanel() {
  const [reviews, setReviews] = useState<WeeklyReview[] | null>(null)
  const [status, setStatus] = useState<AiStatus | null>(null)
  const [settings, setSettings] = useState<PlannerSettings | null>(null)
  const [writing, setWriting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([aiApi.reviews(), aiApi.status(), scheduleApi.settings()])
      .then(([r, s, p]) => {
        setReviews(r)
        setStatus(s)
        setSettings(p)
      })
      .catch((e) => setError(describeError(e).message))
  }, [])

  async function write() {
    setWriting(true)
    setError(null)
    try {
      const review = await aiApi.writeReview()
      setReviews((list) => [review, ...(list ?? []).filter((r) => r.weekStart !== review.weekStart)])
      setStatus((s) => (s ? { ...s, requestsLeftToday: Math.max(0, s.requestsLeftToday - 1) } : s))
    } catch (e) {
      setError(describeError(e).message)
    } finally {
      setWriting(false)
    }
  }

  async function toggleSunday(on: boolean) {
    if (!settings) return
    setError(null)
    try {
      setSettings(await scheduleApi.saveSettings({ ...settings, weeklyReview: on }))
    } catch (e) {
      setError(describeError(e).message)
    }
  }

  const latest = reviews?.find((r) => r.status === 'READY')
  const available = status?.available ?? false

  return (
    <section className={styles.panel} aria-labelledby="review-heading">
      <div className={styles.header}>
        <div>
          <h2 id="review-heading" className={styles.title}>
            Weekly review
          </h2>
          <p className={styles.sub}>{latest ? weekRange(latest.weekStart) : 'A short read on how your week went.'}</p>
        </div>
        {available && (
          <Button variant="ghost" onClick={write} loading={writing} disabled={status?.requestsLeftToday === 0}>
            {latest ? 'Write it again' : 'Write my review'}
          </Button>
        )}
      </div>

      {error && <Alert>{error}</Alert>}
      {status && !available && <p className={styles.muted}>AI reviews aren’t set up on this server yet.</p>}

      {latest?.content ? (
        <article className={styles.review}>
          <h3 className={styles.headline}>{latest.content.headline}</h3>
          <p className={styles.summary}>{latest.content.summary}</p>
          <div className={styles.lists}>
            <ReviewList title="What went well" items={latest.content.wins} />
            <ReviewList title="Patterns" items={latest.content.patterns} />
            <ReviewList title="Try next week" items={latest.content.suggestions} />
          </div>
        </article>
      ) : (
        reviews !== null &&
        available && (
          <p className={styles.muted}>
            No review yet. Write one for last week, or turn on Sunday reviews below.
          </p>
        )
      )}

      {settings && available && (
        <label className={styles.optIn}>
          <input type="checkbox" checked={settings.weeklyReview} onChange={(e) => toggleSunday(e.target.checked)} />
          <span>
            Write my review every Sunday evening
            <span className={styles.muted}>
              {' '}
              Reviews send your week’s totals (focus per day and goal, task counts) to {status?.provider}. Task names and
              notes are never sent.
            </span>
          </span>
        </label>
      )}
    </section>
  )
}

function ReviewList({ title, items }: { title: string; items: string[] }) {
  return (
    <div>
      <h4 className={styles.listTitle}>{title}</h4>
      <ul className={styles.list}>
        {items.map((item) => (
          <li key={item}>{item}</li>
        ))}
      </ul>
    </div>
  )
}
