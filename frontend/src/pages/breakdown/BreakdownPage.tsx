import { useEffect, useState, type FormEvent } from 'react'
import { Link, useSearchParams } from 'react-router'
import { aiApi, type AiStatus, type BreakdownProposal, type ConfirmedTask } from '../../api/ai'
import { describeError } from '../../api/errors'
import { plannerApi, PRIORITIES, PRIORITY_LABELS, type Goal, type Priority } from '../../api/planner'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { buttonClass } from '../../components/buttonStyles'
import { SelectField, TextField } from '../../components/Field'
import { addDays, formatDay, formatMinutes, todayIn } from '../../lib/dates'
import { parseMinutes } from '../../lib/minutes'
import { PageHeader } from '../app/PageHeader'
import styles from './BreakdownPage.module.css'

/** A proposed task as the user is editing it. */
type Draft = {
  key: number
  keep: boolean
  title: string
  minutes: string
  aiMinutes: number
  priority: Priority
  date: string
}

export function BreakdownPage() {
  const { user } = useAuth()
  const [params] = useSearchParams()
  const [today] = useState(() => todayIn(user?.timezone ?? 'UTC'))
  const [goals, setGoals] = useState<Goal[]>([])
  const [status, setStatus] = useState<AiStatus | null>(null)
  const [goalId, setGoalId] = useState(params.get('goal') ?? '')
  const [goal, setGoal] = useState('')
  const [details, setDetails] = useState('')
  const [deadline, setDeadline] = useState(() => addDays(today, 7))
  const [proposal, setProposal] = useState<BreakdownProposal | null>(null)
  const [drafts, setDrafts] = useState<Draft[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState<number | null>(null)

  useEffect(() => {
    plannerApi
      .goals()
      .then((list) => {
        setGoals(list)
        const preset = list.find((g) => g.id === params.get('goal'))
        if (preset) setGoal((g) => g || preset.title)
      })
      .catch(() => {})
    aiApi.status().then(setStatus).catch(() => {})
  }, [params])

  async function propose(e: FormEvent) {
    e.preventDefault()
    if (!goal.trim()) {
      setError('Say what you want to get done.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      const result = await aiApi.breakdown({ goal: goal.trim(), details: details.trim() || undefined, deadline, goalId: goalId || null })
      setProposal(result)
      setStatus((s) => (s ? { ...s, requestsLeftToday: result.aiRequestsLeftToday } : s))
      setDrafts(
        result.tasks.map((t, i) => ({
          key: i,
          keep: true,
          title: t.title,
          minutes: String(t.adjustedMinutes),
          aiMinutes: t.estimatedMinutes,
          priority: t.priority,
          date: t.suggestedDate,
        })),
      )
    } catch (err) {
      setError(describeError(err).message)
    } finally {
      setBusy(false)
    }
  }

  function update(key: number, change: Partial<Draft>) {
    setDrafts((list) => list.map((d) => (d.key === key ? { ...d, ...change } : d)))
  }

  async function confirm() {
    const kept = drafts.filter((d) => d.keep)
    const tasks: ConfirmedTask[] = []
    for (const d of kept) {
      const minutes = d.minutes.trim() ? parseMinutes(d.minutes, 1440) : null
      if (!d.title.trim()) {
        setError('Every task you keep needs a name.')
        return
      }
      if (d.minutes.trim() && minutes === null) {
        setError(`“${d.title}”: enter minutes from 1 to 1440, like 40 or 1h 30.`)
        return
      }
      tasks.push({ title: d.title.trim(), estimatedMinutes: minutes, priority: d.priority, plannedDate: d.date })
    }
    setBusy(true)
    setError(null)
    try {
      const created = await aiApi.confirm(proposal?.goalId ?? null, proposal?.deadline ?? null, tasks)
      setSaved(created.length)
      setProposal(null)
    } catch (err) {
      setError(describeError(err).message)
    } finally {
      setBusy(false)
    }
  }

  function startOver() {
    setProposal(null)
    setSaved(null)
    setError(null)
  }

  const kept = drafts.filter((d) => d.keep)
  const total = kept.reduce((sum, d) => sum + (parseMinutes(d.minutes, 1440) ?? 0), 0)
  const unavailable = status !== null && !status.available

  if (saved !== null) {
    return (
      <div className={styles.page}>
        <PageHeader title="Break down a goal" />
        <section className={styles.done}>
          <h2 className={styles.doneTitle}>
            Added {saved} {saved === 1 ? 'task' : 'tasks'}
          </h2>
          <p>They’re on your planner on the days you chose. Want them fitted around your week?</p>
          <div className={styles.actions}>
            <Link to="/schedule" className={buttonClass('primary')}>
              Plan them into my week
            </Link>
            <Link to="/planner">Open the planner</Link>
            <Button variant="ghost" onClick={startOver}>
              Break down another goal
            </Button>
          </div>
        </section>
      </div>
    )
  }

  return (
    <div className={styles.page}>
      <PageHeader title="Break down a goal" subtitle="Get a first plan of small tasks, then change anything before it’s saved." />
      {error && <Alert>{error}</Alert>}
      {unavailable && <Alert tone="info">AI planning isn’t set up on this server yet.</Alert>}

      {!proposal ? (
        <form className={styles.form} onSubmit={propose} noValidate>
          <TextField
            label="What do you want to get done?"
            value={goal}
            onChange={(e) => setGoal(e.target.value)}
            placeholder="Pass the statistics exam"
            maxLength={200}
          />
          <div className={styles.row}>
            <TextField label="By when?" type="date" value={deadline} min={today} onChange={(e) => setDeadline(e.target.value)} />
            <SelectField
              label="Goal"
              value={goalId}
              onChange={(e) => {
                setGoalId(e.target.value)
                const picked = goals.find((g) => g.id === e.target.value)
                if (picked && !goal.trim()) setGoal(picked.title)
              }}
              hint="The tasks will belong to it."
            >
              <option value="">No goal</option>
              {goals.map((g) => (
                <option key={g.id} value={g.id}>
                  {g.title}
                </option>
              ))}
            </SelectField>
          </div>
          <div className={styles.notes}>
            <label htmlFor="breakdown-details" className={styles.label}>
              Anything that helps <span className={styles.optional}>(optional)</span>
            </label>
            <textarea
              id="breakdown-details"
              className={styles.textarea}
              value={details}
              onChange={(e) => setDetails(e.target.value)}
              rows={3}
              maxLength={1000}
              placeholder="What’s done already, how much time you have, what worries you"
            />
          </div>
          <p className={styles.privacy}>
            Your goal and these notes are sent to {status?.provider ?? 'an AI service'} to suggest tasks.
            {status?.available ? ` ${status.requestsLeftToday} of today’s AI requests left.` : ''}
          </p>
          <div className={styles.actions}>
            <Button type="submit" loading={busy} disabled={unavailable || status?.requestsLeftToday === 0}>
              Suggest tasks
            </Button>
            {busy && <span className={styles.wait}>This can take up to a minute.</span>}
          </div>
        </form>
      ) : (
        <section className={styles.review} aria-labelledby="review-heading">
          <div className={styles.reviewHeader}>
            <div>
              <h2 id="review-heading" className={styles.reviewTitle}>
                {proposal.goal}
              </h2>
              <p className={styles.reviewSub}>
                By {formatDay(proposal.deadline, { weekday: 'long', day: 'numeric', month: 'long' })} ·{' '}
                {kept.length} {kept.length === 1 ? 'task' : 'tasks'}, {formatMinutes(total)}
              </p>
            </div>
          </div>
          {proposal.estimateRatio !== 1 && (
            <p className={styles.ratio}>
              Your tasks usually take {proposal.estimateRatio}× your estimates, so the times below are adjusted. The AI’s
              own estimate is shown under each.
            </p>
          )}

          <div className={styles.columns} aria-hidden="true">
            <span />
            <span>Task</span>
            <span>Minutes</span>
            <span>Priority</span>
            <span>Day</span>
          </div>
          <ol className={styles.tasks}>
            {drafts.map((d, i) => (
              <li key={d.key} className={styles.task} data-dropped={!d.keep || undefined}>
                <input
                  type="checkbox"
                  className={styles.keep}
                  checked={d.keep}
                  onChange={(e) => update(d.key, { keep: e.target.checked })}
                  aria-label={`Keep task ${i + 1}`}
                />
                <input
                  className={styles.titleInput}
                  value={d.title}
                  onChange={(e) => update(d.key, { title: e.target.value })}
                  aria-label={`Task ${i + 1} name`}
                  maxLength={300}
                  disabled={!d.keep}
                />
                <label className={styles.minutes}>
                  <input
                    value={d.minutes}
                    onChange={(e) => update(d.key, { minutes: e.target.value })}
                    aria-label={`Task ${i + 1} minutes`}
                    inputMode="text"
                    disabled={!d.keep}
                  />
                  {String(d.aiMinutes) !== d.minutes && <span className={styles.aiHint}>AI: {formatMinutes(d.aiMinutes)}</span>}
                </label>
                <select
                  value={d.priority}
                  onChange={(e) => update(d.key, { priority: e.target.value as Priority })}
                  aria-label={`Task ${i + 1} priority`}
                  disabled={!d.keep}
                >
                  {PRIORITIES.map((p) => (
                    <option key={p} value={p}>
                      {PRIORITY_LABELS[p]}
                    </option>
                  ))}
                </select>
                <input
                  type="date"
                  value={d.date}
                  min={today}
                  onChange={(e) => update(d.key, { date: e.target.value })}
                  aria-label={`Task ${i + 1} day`}
                  disabled={!d.keep}
                />
              </li>
            ))}
          </ol>

          <div className={styles.actions}>
            <Button onClick={confirm} loading={busy} disabled={kept.length === 0}>
              Add {kept.length} {kept.length === 1 ? 'task' : 'tasks'}
            </Button>
            <Button variant="ghost" onClick={startOver} disabled={busy}>
              Start over
            </Button>
          </div>
        </section>
      )}
    </div>
  )
}
