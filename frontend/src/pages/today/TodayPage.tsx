import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useDataChanged } from '../../lib/dataEvents'
import { Link, useNavigate } from 'react-router'
import { describeError } from '../../api/errors'
import { plannerApi, type Goal, type Task } from '../../api/planner'
import { statsApi, type StreakStats, type TodayStats } from '../../api/stats'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { buttonClass } from '../../components/buttonStyles'
import { Spinner } from '../../components/Spinner'
import { remainingSeconds, sessionMinutesFor } from '../../focus/timer'
import { useFocusSession } from '../../focus/useFocusSession'
import { addDays, formatClock, formatMinutes, todayIn } from '../../lib/dates'
import { PageHeader } from '../app/PageHeader'
import { TaskDialog } from '../tasks/TaskDialog'
import { TaskRow } from './TaskRow'
import { TodayAside } from './TodayAside'
import { completeTask } from '../../sound/completeTask'
import styles from './TodayPage.module.css'

function greeting(hour: number): string {
  if (hour < 5) return 'Working late'
  if (hour < 12) return 'Good morning'
  if (hour < 18) return 'Good afternoon'
  return 'Good evening'
}

const QUICK_ESTIMATES = [15, 25, 45, 60, 90]

export function TodayPage() {
  const { user } = useAuth()
  const timeZone = user?.timezone ?? 'UTC'
  const navigate = useNavigate()
  const [now] = useState(() => new Date())
  const today = todayIn(timeZone, now)
  const hour = Number(new Intl.DateTimeFormat('en-GB', { hour: 'numeric', hourCycle: 'h23', timeZone }).format(now))
  const dateLabel = new Intl.DateTimeFormat(undefined, { weekday: 'long', month: 'long', day: 'numeric', timeZone }).format(now)

  const [tasks, setTasks] = useState<Task[] | null>(null)
  const [goals, setGoals] = useState<Goal[]>([])
  const [stats, setStats] = useState<TodayStats | null>(null)
  const [streak, setStreak] = useState<StreakStats | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [editing, setEditing] = useState<Task | null>(null)
  const [title, setTitle] = useState('')
  const [estimate, setEstimate] = useState('25')
  const [adding, setAdding] = useState(false)
  const focus = useFocusSession()

  const loadStats = useCallback(async () => {
    try {
      const [s, k] = await Promise.all([statsApi.today(), statsApi.streak()])
      setStats(s)
      setStreak(k)
    } catch {
      // Stats are a nice-to-have on this page; the task list still works without them.
    }
  }, [])

  useEffect(() => {
    let cancelled = false
    Promise.all([plannerApi.tasks(today, today), plannerApi.goals(true)])
      .then(([t, g]) => {
        if (cancelled) return
        setTasks(t)
        setGoals(g)
      })
      .catch((e) => !cancelled && setError(describeError(e).message))
    // oxlint-disable-next-line react/set-state-in-effect -- async: state is only set after the request resolves
    void loadStats()
    return () => {
      cancelled = true
    }
  }, [today, loadStats])

  useDataChanged(() => {
    plannerApi.tasks(today, today).then(setTasks).catch((e) => setError(describeError(e).message))
    void loadStats()
  })

  const replace = (task: Task) =>
    setTasks((list) => {
      if (!list) return list
      // A task moved to another day leaves today's list.
      if (task.plannedDate !== today) return list.filter((t) => t.id !== task.id)
      return list.some((t) => t.id === task.id) ? list.map((t) => (t.id === task.id ? task : t)) : [...list, task]
    })

  async function run(action: () => Promise<Task | void>, refreshStats = true) {
    setError(null)
    try {
      const result = await action()
      if (result) replace(result)
      if (refreshStats) void loadStats()
    } catch (e) {
      setError(describeError(e).message)
    }
  }

  async function addTask(e: FormEvent) {
    e.preventDefault()
    if (!title.trim()) return
    setAdding(true)
    await run(async () => {
      const task = await plannerApi.createTask({
        title: title.trim(),
        plannedDate: today,
        estimatedMinutes: estimate ? Number(estimate) : null,
      })
      setTitle('')
      return task
    })
    setAdding(false)
  }

  async function startFocus(task: Task) {
    setError(null)
    const session = await focus.start({ taskId: task.id, plannedMinutes: sessionMinutesFor(task.estimatedMinutes) })
    if (session) navigate('/focus')
  }

  const goalById = new Map(goals.map((g) => [g.id, g]))
  const open = tasks?.filter((t) => t.status === 'TODO') ?? []
  const finished = tasks?.filter((t) => t.status !== 'TODO') ?? []
  const activeTask = focus.session?.taskId ? tasks?.find((t) => t.id === focus.session?.taskId) : undefined

  return (
    <div className={styles.layout}>
      <div className={styles.page}>
        <PageHeader title={greeting(hour)} subtitle={dateLabel} />

        {focus.session && (
          <section className={styles.session} aria-label="Focus session in progress">
            <span className={styles.sessionPulse} data-paused={focus.session.status === 'PAUSED' || undefined} aria-hidden="true" />
            <div className={styles.sessionText}>
              <p className={styles.sessionTitle}>
                {focus.session.status === 'PAUSED' ? 'Paused' : 'Focusing'}
                {activeTask ? ` on ${activeTask.title}` : ''}
              </p>
              <p className={styles.sessionTime}>
                <time className="tabular">
                  {(() => {
                    const left = remainingSeconds(focus.session, focus.focusedSeconds)
                    return left === null ? formatClock(focus.focusedSeconds) : `${formatClock(left)} left`
                  })()}
                </time>
              </p>
            </div>
            <Link to="/focus" className={buttonClass('primary')}>
              Open timer
            </Link>
          </section>
        )}

        <section className={styles.summary} aria-label="Today so far">
          <Meter planned={stats?.plannedMinutes ?? 0} focused={stats?.focusMinutes ?? 0} />
          <dl className={styles.figures}>
            <div>
              <dt>Planned</dt>
              <dd className="tabular">{formatMinutes(stats?.plannedMinutes ?? 0)}</dd>
            </div>
            <div>
              <dt>Focused</dt>
              <dd className="tabular">{formatMinutes(stats?.focusMinutes ?? 0)}</dd>
            </div>
            <div>
              <dt>Done</dt>
              <dd className="tabular">
                {stats?.tasksDone ?? 0} of {stats?.tasksTotal ?? 0}
              </dd>
            </div>
            <div>
              <dt>Streak</dt>
              <dd className="tabular">
                {streak?.current ?? 0} {streak?.current === 1 ? 'day' : 'days'}
              </dd>
            </div>
          </dl>
        </section>

        {(error ?? focus.error) && <Alert>{error ?? focus.error}</Alert>}

        <form className={styles.add} onSubmit={addTask}>
          <label htmlFor="new-task" className={styles.visuallyHidden}>
            New task for today
          </label>
          <input
            id="new-task"
            className={styles.addInput}
            placeholder="Add a task for today"
            value={title}
            onChange={(e) => setTitle(e.target.value)}
            maxLength={300}
            autoComplete="off"
          />
          <label htmlFor="new-task-estimate" className={styles.visuallyHidden}>
            Estimate
          </label>
          <select
            id="new-task-estimate"
            className={styles.addSelect}
            value={estimate}
            onChange={(e) => setEstimate(e.target.value)}
          >
            <option value="">No estimate</option>
            {QUICK_ESTIMATES.map((m) => (
              <option key={m} value={m}>
                {formatMinutes(m)}
              </option>
            ))}
          </select>
          <Button type="submit" loading={adding} disabled={!title.trim()}>
            Add
          </Button>
        </form>

        {tasks === null && !error ? (
          <div className={styles.loading}>
            <Spinner label="Loading tasks" />
          </div>
        ) : open.length === 0 ? (
          <div className={styles.empty}>
            <p className={styles.emptyTitle}>{finished.length ? 'Everything for today is handled.' : 'Nothing planned for today.'}</p>
            <p>
              {finished.length
                ? 'Add something else above, or plan tomorrow in the planner.'
                : 'Add a task above, or lay out the whole week in the planner.'}{' '}
              <Link to="/planner">Open the planner</Link>
            </p>
          </div>
        ) : (
          <ul className={styles.list} aria-label="Tasks for today">
            {open.map((task) => (
              <TaskRow
                key={task.id}
                task={task}
                goal={task.goalId ? goalById.get(task.goalId) : undefined}
                focusState={
                  focus.session?.taskId === task.id ? 'this' : focus.session ? 'other' : 'none'
                }
                onToggle={() => run(() => completeTask(task.id))}
                onStartFocus={() => startFocus(task)}
                onEdit={() => setEditing(task)}
                onTomorrow={() => run(() => plannerApi.moveTask(task.id, addDays(today, 1)))}
                onSkip={() => run(() => plannerApi.setStatus(task.id, 'skip'))}
              />
            ))}
          </ul>
        )}

        {finished.length > 0 && (
          <details className={styles.finished}>
            <summary>
              Done and skipped <span className="tabular">({finished.length})</span>
            </summary>
            <ul className={styles.list} aria-label="Done and skipped">
              {finished.map((task) => (
                <TaskRow
                  key={task.id}
                  task={task}
                  goal={task.goalId ? goalById.get(task.goalId) : undefined}
                  focusState="none"
                  onToggle={() => run(() => plannerApi.setStatus(task.id, 'reopen'))}
                  onEdit={() => setEditing(task)}
                />
              ))}
            </ul>
          </details>
        )}

        {editing && (
          <TaskDialog
            task={editing}
            date={today}
            goals={goals}
            onClose={() => setEditing(null)}
            onSaved={(t) => {
              replace(t)
              void loadStats()
            }}
            onDeleted={(id) => {
              setTasks((list) => list?.filter((t) => t.id !== id) ?? list)
              void loadStats()
            }}
          />
        )}
      </div>
      <TodayAside today={today} timeZone={timeZone} hasTasks={Boolean(tasks?.length)} />
    </div>
  )
}

/** Focused time against planned time on one track; overflow past the plan shows as a full bar. */
function Meter({ planned, focused }: { planned: number; focused: number }) {
  const scale = Math.max(planned, focused, 1)
  const label =
    planned === 0
      ? `${formatMinutes(focused)} focused, nothing estimated yet`
      : `${formatMinutes(focused)} focused of ${formatMinutes(planned)} planned`
  return (
    <div className={styles.meter} role="img" aria-label={label}>
      <div className={styles.meterPlanned} style={{ width: `${(planned / scale) * 100}%` }} />
      <div className={styles.meterFocused} style={{ width: `${(focused / scale) * 100}%` }} />
    </div>
  )
}
