import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router'
import type { FocusSession } from '../../api/focus'
import { describeError } from '../../api/errors'
import { plannerApi, type Task } from '../../api/planner'
import { statsApi } from '../../api/stats'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Field'
import { FullPageSpinner } from '../../components/Spinner'
import { breakMinutesAfter, MAX_SESSION_MINUTES, remainingSeconds, sessionMinutesFor } from '../../focus/timer'
import { useFocusSession } from '../../focus/useFocusSession'
import { addDays, formatClock, formatDay, formatMinutes, todayIn } from '../../lib/dates'
import { describeMinutes, parseMinutes } from '../../lib/minutes'
import styles from './FocusPage.module.css'

const LENGTHS = [15, 25, 50, 90]
/** The picker offers today's open tasks and those planned for the next few days. */
const DAYS_AHEAD = 6
const MAX_LENGTH = MAX_SESSION_MINUTES

type Finished = { session: FocusSession; task?: Task; breakMinutes: number }
type Break = { minutes: number; endsAt: number }

/** A short two-note chime, so the end of a session is noticed without looking. */
function chime() {
  try {
    const ctx = new AudioContext()
    ;[660, 880].forEach((freq, i) => {
      const osc = ctx.createOscillator()
      const gain = ctx.createGain()
      osc.frequency.value = freq
      gain.gain.setValueAtTime(0.0001, ctx.currentTime + i * 0.18)
      gain.gain.exponentialRampToValueAtTime(0.15, ctx.currentTime + i * 0.18 + 0.02)
      gain.gain.exponentialRampToValueAtTime(0.0001, ctx.currentTime + i * 0.18 + 0.5)
      osc.connect(gain).connect(ctx.destination)
      osc.start(ctx.currentTime + i * 0.18)
      osc.stop(ctx.currentTime + i * 0.18 + 0.55)
    })
    window.setTimeout(() => void ctx.close(), 1500)
  } catch {
    // No audio available; the screen still shows the session ended.
  }
}

export function FocusPage() {
  const { user } = useAuth()
  const [today] = useState(() => todayIn(user?.timezone ?? 'UTC'))
  const focus = useFocusSession()
  const [tasks, setTasks] = useState<Task[]>([])
  const [taskId, setTaskId] = useState('')
  const [length, setLength] = useState(25)
  const [custom, setCustom] = useState(false)
  const [customLength, setCustomLength] = useState('')
  const [customError, setCustomError] = useState<string | null>(null)
  const [finished, setFinished] = useState<Finished | null>(null)
  const [pause, setPause] = useState<Break | null>(null)
  const [error, setError] = useState<string | null>(null)
  const ending = useRef(false)

  useEffect(() => {
    plannerApi
      .tasks(today, addDays(today, DAYS_AHEAD))
      .then(setTasks)
      .catch(() => {})
  }, [today])

  const session = focus.session
  const remaining = session ? remainingSeconds(session, focus.focusedSeconds) : null
  const task = session?.taskId ? tasks.find((t) => t.id === session.taskId) : undefined

  async function finish() {
    if (ending.current) return
    ending.current = true
    const ended = await focus.end()
    ending.current = false
    if (!ended) return
    chime()
    let sessionsToday = 1
    try {
      sessionsToday = (await statsApi.today()).sessionsCompleted
    } catch {
      // Fall back to a short break.
    }
    setFinished({ session: ended, task, breakMinutes: breakMinutesAfter(sessionsToday) })
  }

  // A timed session ends itself when the time is up.
  useEffect(() => {
    // oxlint-disable-next-line react/set-state-in-effect -- async: state is only set after the request resolves
    if (session?.status === 'RUNNING' && remaining === 0) void finish()
  })

  // Show the countdown in the tab title.
  useEffect(() => {
    const previous = document.title
    if (session) {
      const shown = remaining ?? focus.focusedSeconds
      document.title = `${formatClock(shown)} ${session.status === 'PAUSED' ? 'paused' : 'focus'} · FocusPlan`
    } else if (pause) {
      document.title = `Break · FocusPlan`
    }
    return () => {
      document.title = previous
    }
  })

  async function start() {
    const minutes = custom ? parseMinutes(customLength, MAX_LENGTH) : length
    if (minutes === null) {
      setCustomError('Enter minutes from 1 to 240, like 40 or 1h 15.')
      return
    }
    setCustomError(null)
    setError(null)
    setFinished(null)
    setPause(null)
    await focus.start({ taskId: taskId || undefined, plannedMinutes: minutes })
  }

  async function markTaskDone(t: Task) {
    try {
      const updated = await plannerApi.setStatus(t.id, 'complete')
      setTasks((list) => list.map((x) => (x.id === updated.id ? updated : x)))
      setFinished((f) => (f ? { ...f, task: updated } : f))
    } catch (e) {
      setError(describeError(e).message)
    }
  }

  if (focus.loading) return <FullPageSpinner />

  const shownError = error ?? focus.error

  // 1. A session is running or paused.
  if (session) {
    const total = (session.plannedMinutes ?? 0) * 60
    const progress = total ? Math.min(1, focus.focusedSeconds / total) : 0
    return (
      <div className={styles.page}>
        {shownError && <Alert>{shownError}</Alert>}
        <p className={styles.context}>{task ? task.title : 'Focus session'}</p>
        <Ring progress={progress} tone="focus" paused={session.status === 'PAUSED'}>
          <time className={styles.clock} aria-live="off">
            {formatClock(remaining ?? focus.focusedSeconds)}
          </time>
          <span className={styles.clockLabel}>
            {session.status === 'PAUSED' ? 'Paused' : remaining === null ? 'focused' : 'left'}
          </span>
        </Ring>
        <div className={styles.controls}>
          {session.status === 'RUNNING' ? (
            <Button variant="ghost" onClick={() => void focus.pause()}>
              Pause
            </Button>
          ) : (
            <Button onClick={() => void focus.resume()}>Resume</Button>
          )}
          <Button variant={session.status === 'PAUSED' ? 'ghost' : 'primary'} onClick={() => void finish()}>
            End session
          </Button>
        </div>
        <p className={styles.note}>
          The timer keeps running if you close this tab. Sessions left untouched for 3 hours are closed automatically.
        </p>
      </div>
    )
  }

  // 2. On a break.
  if (pause) {
    return (
      <div className={styles.page}>
        <p className={styles.context}>Break</p>
        <BreakTimer key={pause.endsAt} pause={pause} onDone={() => setPause(null)} />
        <div className={styles.controls}>
          <Button variant="ghost" onClick={() => setPause(null)}>
            Skip break
          </Button>
        </div>
        <p className={styles.note}>Step away from the screen. Breaks aren’t counted as focus time.</p>
      </div>
    )
  }

  // 3. Just finished a session.
  if (finished) {
    const minutes = Math.floor(finished.session.focusedSeconds / 60)
    const done = finished.task?.status === 'DONE'
    return (
      <div className={styles.page}>
        {shownError && <Alert>{shownError}</Alert>}
        <div className={styles.summary}>
          <h1 className={styles.summaryTitle}>Session complete</h1>
          <p className={styles.summaryText}>
            {minutes < 1 ? 'Under a minute' : formatMinutes(minutes)} of focus
            {finished.task ? ` on ${finished.task.title}` : ''}.
          </p>
        </div>
        <div className={styles.controls}>
          <Button onClick={() => setPause({ minutes: finished.breakMinutes, endsAt: Date.now() + finished.breakMinutes * 60_000 })}>
            Take a {finished.breakMinutes} minute break
          </Button>
          {finished.task && !done && (
            <Button variant="ghost" onClick={() => void markTaskDone(finished.task!)}>
              Mark task done
            </Button>
          )}
          <Button variant="ghost" onClick={() => setFinished(null)}>
            Focus again
          </Button>
        </div>
        {done && <p className={styles.note}>Marked done.</p>}
      </div>
    )
  }

  // 4. Idle: choose what to focus on.
  const open = tasks.filter((t) => t.status === 'TODO')
  const byDay: [string, Task[]][] = []
  for (const t of [...open].sort((a, b) => a.plannedDate.localeCompare(b.plannedDate) || a.position - b.position)) {
    const last = byDay.at(-1)
    if (last && last[0] === t.plannedDate) last[1].push(t)
    else byDay.push([t.plannedDate, [t]])
  }

  function dayLabel(day: string): string {
    if (day === today) return 'Today'
    if (day === addDays(today, 1)) return 'Tomorrow'
    return formatDay(day, { weekday: 'long', day: 'numeric', month: 'short' })
  }

  /** Picks a task and, if it has an estimate, uses that (capped at one session's limit) as the length. */
  function chooseTask(id: string) {
    setTaskId(id)
    const estimate = open.find((t) => t.id === id)?.estimatedMinutes
    if (!estimate) return
    const minutes = sessionMinutesFor(estimate)
    setCustomError(null)
    if (LENGTHS.includes(minutes)) {
      setLength(minutes)
      setCustom(false)
    } else {
      setCustom(true)
      setCustomLength(String(minutes))
    }
  }
  return (
    <div className={styles.page}>
      {shownError && <Alert>{shownError}</Alert>}
      <div className={styles.setup}>
        <h1 className={styles.setupTitle}>What are you focusing on?</h1>
        <label className={styles.fieldLabel} htmlFor="focus-task">
          Task
        </label>
        <select id="focus-task" className={styles.select} value={taskId} onChange={(e) => chooseTask(e.target.value)}>
          <option value="">No particular task</option>
          {byDay.map(([day, list]) => (
            <optgroup key={day} label={dayLabel(day)}>
              {list.map((t) => (
                <option key={t.id} value={t.id}>
                  {t.estimatedMinutes ? `${t.title} (${formatMinutes(t.estimatedMinutes)})` : t.title}
                </option>
              ))}
            </optgroup>
          ))}
        </select>
        {open.length === 0 && (
          <p className={styles.hint}>
            Nothing planned for this week. <Link to="/planner">Add a task</Link> to track focus against it.
          </p>
        )}
        <fieldset className={styles.lengths}>
          <legend className={styles.fieldLabel}>Length</legend>
          {LENGTHS.map((m) => (
            <label key={m} className={styles.length}>
              <input
                type="radio"
                name="length"
                value={m}
                checked={!custom && length === m}
                onChange={() => {
                  setLength(m)
                  setCustom(false)
                  setCustomError(null)
                }}
              />
              <span className="tabular">{m} min</span>
            </label>
          ))}
          <label className={styles.length}>
            <input type="radio" name="length" value="custom" checked={custom} onChange={() => setCustom(true)} />
            <span>Custom</span>
          </label>
        </fieldset>
        {custom && (
          <div className={styles.custom}>
            <TextField
              label="Minutes"
              value={customLength}
              onChange={(e) => {
                setCustomLength(e.target.value)
                setCustomError(null)
              }}
              onKeyDown={(e) => {
                if (e.key === 'Enter') void start()
              }}
              placeholder="e.g. 40 or 1h 15"
              hint={
                parseMinutes(customLength, MAX_LENGTH) !== null
                  ? describeMinutes(parseMinutes(customLength, MAX_LENGTH)!)
                  : 'Up to 4 hours.'
              }
              error={customError ?? undefined}
              autoFocus
              autoComplete="off"
            />
          </div>
        )}
        <Button block onClick={() => void start()}>
          Start focus
        </Button>
      </div>
    </div>
  )
}

function Ring({
  progress,
  tone,
  paused = false,
  children,
}: {
  progress: number
  tone: 'focus' | 'break'
  paused?: boolean
  children: React.ReactNode
}) {
  const r = 108
  const c = 2 * Math.PI * r
  return (
    <div className={styles.ring} data-tone={tone} data-paused={paused || undefined}>
      <svg viewBox="0 0 240 240" aria-hidden="true">
        <circle className={styles.track} cx="120" cy="120" r={r} />
        <circle
          className={styles.progress}
          cx="120"
          cy="120"
          r={r}
          strokeDasharray={c}
          strokeDashoffset={c * (1 - progress)}
          transform="rotate(-90 120 120)"
        />
      </svg>
      <div className={styles.ringInner}>{children}</div>
    </div>
  )
}

function BreakTimer({ pause, onDone }: { pause: Break; onDone: () => void }) {
  const [now, setNow] = useState(() => Date.now())
  const left = Math.max(0, (pause.endsAt - now) / 1000)
  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), 1000)
    return () => window.clearInterval(id)
  }, [])
  useEffect(() => {
    if (left === 0) {
      chime()
      onDone()
    }
  }, [left, onDone])
  return (
    <Ring progress={1 - left / (pause.minutes * 60)} tone="break">
      <time className={styles.clock}>{formatClock(left)}</time>
      <span className={styles.clockLabel}>left</span>
    </Ring>
  )
}
