import { useCallback, useEffect, useState } from 'react'
import { Link } from 'react-router'
import { calendarsApi, type Calendars } from '../../api/calendars'
import { progressApi, type Progress } from '../../api/progress'
import { scheduleApi, type TimeBlock } from '../../api/schedule'
import { statsApi, type WeekStats } from '../../api/stats'
import { useDataChanged } from '../../lib/dataEvents'
import { formatDay, formatMinutes } from '../../lib/dates'
import { formatTimeIn } from '../../lib/zonedTime'
import styles from './TodayAside.module.css'

const HIDE_KEY = 'focusplan.gettingStartedHidden'

type Loaded = { blocks?: TimeBlock[]; week?: WeekStats; progress?: Progress; calendars?: Calendars }

/** What surrounds today's list: the day's schedule, first steps for new people, the week and the level. */
export function TodayAside({ today, timeZone, hasTasks }: { today: string; timeZone: string; hasTasks: boolean }) {
  const [data, setData] = useState<Loaded>({})

  const load = useCallback(() => {
    // Each part is an extra: one that fails to load is left out, and the task list still works.
    const put = (part: Loaded) => setData((d) => ({ ...d, ...part }))
    scheduleApi.blocks(today, today).then((blocks) => put({ blocks }), () => {})
    statsApi.week().then((week) => put({ week }), () => {})
    progressApi.get().then((progress) => put({ progress }), () => {})
    calendarsApi.get().then((calendars) => put({ calendars }), () => {})
  }, [today])

  useEffect(load, [load])
  useDataChanged(load)

  const { blocks, week, progress, calendars } = data
  return (
    <aside className={styles.aside} aria-label="Your day and week">
      {blocks && progress && calendars && (
        <GettingStarted
          steps={[
            { done: hasTasks || progress.totals.tasksCompleted > 0, label: 'Add your first task' },
            { done: blocks.some((b) => b.kind === 'PLAN'), label: 'Give today’s tasks a time', to: '/schedule' },
            { done: progress.totals.sessions > 0, label: 'Finish a focus session', to: '/focus' },
            { done: calendars.feedOn || calendars.imports.length > 0, label: 'Connect your calendar', to: '/connections' },
          ]}
        />
      )}
      {blocks && <Agenda blocks={blocks} timeZone={timeZone} />}
      {week && <Week week={week} today={today} />}
      {progress && <Level progress={progress} />}
    </aside>
  )
}

function GettingStarted({ steps }: { steps: { done: boolean; label: string; to?: string }[] }) {
  const [hidden, setHidden] = useState(() => localStorage.getItem(HIDE_KEY) === 'true')
  const done = steps.filter((s) => s.done).length
  if (hidden || done === steps.length) return null
  return (
    <section className={styles.start} aria-labelledby="start-heading">
      <h2 id="start-heading" className={styles.heading}>
        Get set up
        <span className={styles.aux}>
          {done} of {steps.length} done
        </span>
      </h2>
      <ul className={styles.steps}>
        {steps.map((s) => (
          <li key={s.label} data-done={s.done || undefined}>
            <span className={styles.tick} aria-hidden="true">
              {s.done && '✓'}
            </span>
            {s.to && !s.done ? <Link to={s.to}>{s.label}</Link> : s.label}
            {s.done && <span className={styles.srOnly}> (done)</span>}
          </li>
        ))}
      </ul>
      <button
        type="button"
        className={styles.hide}
        onClick={() => {
          localStorage.setItem(HIDE_KEY, 'true')
          setHidden(true)
        }}
      >
        Hide this
      </button>
    </section>
  )
}

function Agenda({ blocks, timeZone }: { blocks: TimeBlock[]; timeZone: string }) {
  const [now, setNow] = useState(() => Date.now())
  useEffect(() => {
    const id = window.setInterval(() => setNow(Date.now()), 30_000)
    return () => window.clearInterval(id)
  }, [])
  const sorted = [...blocks].sort((a, b) => a.startAt.localeCompare(b.startAt))
  const next = sorted.findIndex((b) => Date.parse(b.endAt) > now)

  return (
    <section aria-labelledby="agenda-heading">
      <h2 id="agenda-heading" className={styles.heading}>
        Today’s schedule
        <Link to="/schedule" className={styles.aux}>
          See the week
        </Link>
      </h2>
      {sorted.length === 0 ? (
        <p className={styles.empty}>
          Nothing has a time yet. <Link to="/schedule">Plan your week</Link> and FocusPlan finds room for your tasks.
        </p>
      ) : (
        <ol className={styles.agenda}>
          {sorted.map((b, i) => {
            const current = Date.parse(b.startAt) <= now && Date.parse(b.endAt) > now
            return (
              <li
                key={b.id}
                className={styles.block}
                data-kind={b.kind.toLowerCase()}
                data-past={Date.parse(b.endAt) <= now || undefined}
                data-current={current || undefined}
              >
                <span className={styles.blockTime}>
                  {formatTimeIn(b.startAt, timeZone)}–{formatTimeIn(b.endAt, timeZone)}
                </span>
                <span className={styles.blockTitle}>{b.title}</span>
                {current ? <span className={styles.tag}>Now</span> : i === next && <span className={styles.tag}>Next</span>}
              </li>
            )
          })}
        </ol>
      )}
    </section>
  )
}

function Week({ week, today }: { week: WeekStats; today: string }) {
  const most = Math.max(...week.days.map((d) => d.focusMinutes), 60)
  return (
    <section aria-labelledby="week-heading">
      <h2 id="week-heading" className={styles.heading}>
        Focus this week
        <span className={`${styles.aux} tabular`}>{formatMinutes(week.totalMinutes)}</span>
      </h2>
      <ol className={styles.week}>
        {week.days.map((d, i) => (
          <li key={d.date} data-today={d.date === today || undefined} title={formatMinutes(d.focusMinutes)}>
            <span className={styles.barTrack} aria-hidden="true">
              <span className={styles.bar} style={{ height: `${(d.focusMinutes / most) * 100}%`, animationDelay: `${i * 50}ms` }} />
            </span>
            <span aria-hidden="true">{formatDay(d.date, { weekday: 'narrow' })}</span>
            <span className={styles.srOnly}>
              {formatDay(d.date, { weekday: 'long' })}: {formatMinutes(d.focusMinutes)}
            </span>
          </li>
        ))}
      </ol>
    </section>
  )
}

function Level({ progress }: { progress: Progress }) {
  const span = Math.max(progress.nextLevelXp - progress.levelStartXp, 1)
  const into = Math.min(Math.max(progress.xp - progress.levelStartXp, 0), span)
  const earned = progress.badges.filter((b) => b.earnedAt).length
  return (
    <section aria-labelledby="level-heading">
      <h2 id="level-heading" className={styles.heading}>
        Level {progress.level}
        <Link to="/progress" className={styles.aux}>
          {earned} of {progress.badges.length} badges
        </Link>
      </h2>
      <div className={styles.xpTrack} aria-hidden="true">
        <div className={styles.xp} style={{ width: `${(into / span) * 100}%` }} />
      </div>
      <p className={styles.note}>
        <span className="tabular">{progress.nextLevelXp - progress.xp}</span> XP to level {progress.level + 1}
      </p>
    </section>
  )
}
