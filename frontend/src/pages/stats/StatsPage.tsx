import { useEffect, useState } from 'react'
import { describeError } from '../../api/errors'
import { statsApi, type StreakStats, type TodayStats, type WeekStats } from '../../api/stats'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { goalVar } from '../../lib/goals'
import { addDays, formatDay, formatMinutes, todayIn, weekStart } from '../../lib/dates'
import { PageHeader } from '../app/PageHeader'
import styles from './StatsPage.module.css'
import { WeeklyReviewPanel } from './WeeklyReviewPanel'

export function StatsPage() {
  const { user } = useAuth()
  const [today] = useState(() => todayIn(user?.timezone ?? 'UTC'))
  const [start, setStart] = useState(() => weekStart(today))
  const [week, setWeek] = useState<WeekStats | null>(null)
  const [day, setDay] = useState<TodayStats | null>(null)
  const [streak, setStreak] = useState<StreakStats | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    Promise.all([statsApi.today(), statsApi.streak()])
      .then(([d, s]) => {
        setDay(d)
        setStreak(s)
      })
      .catch((e) => setError(describeError(e).message))
  }, [])

  useEffect(() => {
    let cancelled = false
    statsApi
      .week(start)
      .then((w) => !cancelled && setWeek(w))
      .catch((e) => !cancelled && setError(describeError(e).message))
    return () => {
      cancelled = true
    }
  }, [start])

  const thisWeek = weekStart(today)

  return (
    <div className={styles.page}>
      <PageHeader title="Stats" subtitle="Where your focus time actually went." />
      {error && <Alert>{error}</Alert>}

      <section className={styles.tiles} aria-label="Today and streaks">
        <div className={styles.tile}>
          <p className={styles.tileLabel}>Focused today</p>
          <p className={styles.tileValue}>{formatMinutes(day?.focusMinutes ?? 0)}</p>
          <p className={styles.tileNote}>
            {day && day.plannedMinutes > 0 ? `of ${formatMinutes(day.plannedMinutes)} planned` : 'No estimates on today’s tasks'}
          </p>
        </div>
        <div className={styles.tile}>
          <p className={styles.tileLabel}>Current streak</p>
          <p className={styles.tileValue}>
            {streak?.current ?? 0} <span className={styles.unit}>{streak?.current === 1 ? 'day' : 'days'}</span>
          </p>
          <p className={styles.tileNote}>
            {streak && !streak.todayCounts
              ? `Focus ${streak.thresholdMinutes} minutes today to keep it going`
              : 'Today already counts'}
          </p>
        </div>
        <div className={styles.tile}>
          <p className={styles.tileLabel}>Longest streak</p>
          <p className={styles.tileValue}>
            {streak?.longest ?? 0} <span className={styles.unit}>{streak?.longest === 1 ? 'day' : 'days'}</span>
          </p>
          <p className={styles.tileNote}>A day counts with {streak?.thresholdMinutes ?? 25}+ minutes of focus</p>
        </div>
      </section>

      <section className={styles.panel} aria-labelledby="week-heading">
        <header className={styles.panelHeader}>
          <div>
            <h2 id="week-heading" className={styles.panelTitle}>
              Focus by day
            </h2>
            <p className={styles.panelSub}>
              {formatDay(start, { day: 'numeric', month: 'short' })} – {formatDay(addDays(start, 6), { day: 'numeric', month: 'short' })}
              {week ? ` · ${formatMinutes(week.totalMinutes)} in total` : ''}
            </p>
          </div>
          <nav className={styles.weekNav} aria-label="Week">
            <Button variant="ghost" onClick={() => setStart(addDays(start, -7))}>
              Previous
            </Button>
            <Button variant="ghost" onClick={() => setStart(thisWeek)} disabled={start === thisWeek}>
              This week
            </Button>
            <Button variant="ghost" onClick={() => setStart(addDays(start, 7))} disabled={start >= thisWeek}>
              Next
            </Button>
          </nav>
        </header>
        {week ? <DayChart week={week} today={today} threshold={streak?.thresholdMinutes ?? 25} /> : <Spinner label="Loading week" />}
      </section>

      <section className={styles.panel} aria-labelledby="goals-heading">
        <header className={styles.panelHeader}>
          <div>
            <h2 id="goals-heading" className={styles.panelTitle}>
              Focus by goal
            </h2>
            <p className={styles.panelSub}>Same week, grouped by the goal of the task you focused on.</p>
          </div>
        </header>
        {week && <GoalBars week={week} />}
      </section>

      <WeeklyReviewPanel />
    </div>
  )
}

/** One series: minutes per day, with the streak threshold as a reference line. */
function DayChart({ week, today, threshold }: { week: WeekStats; today: string; threshold: number }) {
  const max = Math.max(60, threshold, ...week.days.map((d) => d.focusMinutes))
  // Round the scale up to a whole hour (or half hour when small) for tidy gridlines.
  const step = max > 180 ? 60 : 30
  const top = Math.ceil(max / step) * step
  const ticks = Array.from({ length: top / step + 1 }, (_, i) => i * step)
  const [active, setActive] = useState<string | null>(null)

  if (week.totalMinutes === 0) {
    return <p className={styles.empty}>No completed focus sessions this week.</p>
  }

  return (
    <>
      <div className={styles.chart}>
        <div className={styles.axis} aria-hidden="true">
          {ticks
            .slice()
            .reverse()
            .map((t) => (
              <span key={t}>{t === 0 ? '0' : formatMinutes(t)}</span>
            ))}
        </div>
        <div className={styles.plot}>
          {ticks.map((t) => (
            <div key={t} className={styles.grid} style={{ bottom: `${(t / top) * 100}%` }} aria-hidden="true" />
          ))}
          <div className={styles.threshold} style={{ bottom: `${(threshold / top) * 100}%` }} aria-hidden="true">
            <span>{threshold}m streak line</span>
          </div>
          <ul className={styles.bars} aria-label="Focus minutes per day">
            {week.days.map((d) => {
              const label = `${formatDay(d.date, { weekday: 'long', day: 'numeric', month: 'long' })}: ${formatMinutes(d.focusMinutes)}`
              return (
                <li
                  key={d.date}
                  className={styles.barSlot}
                  tabIndex={0}
                  aria-label={label}
                  onPointerEnter={() => setActive(d.date)}
                  onPointerLeave={() => setActive((a) => (a === d.date ? null : a))}
                  onFocus={() => setActive(d.date)}
                  onBlur={() => setActive(null)}
                  data-active={active === d.date || undefined}
                >
                  <div className={styles.bar} style={{ height: `${(d.focusMinutes / top) * 100}%` }} data-today={d.date === today || undefined} />
                  {active === d.date && (
                    <div className={styles.tooltip} role="presentation" style={{ bottom: `calc(${(d.focusMinutes / top) * 100}% + 8px)` }}>
                      <strong className="tabular">{formatMinutes(d.focusMinutes)}</strong>
                      <span>{formatDay(d.date, { weekday: 'short', day: 'numeric', month: 'short' })}</span>
                    </div>
                  )}
                </li>
              )
            })}
          </ul>
        </div>
        <div className={styles.labels} aria-hidden="true">
          {week.days.map((d) => (
            <span key={d.date} data-today={d.date === today || undefined}>
              {formatDay(d.date, { weekday: 'short' })}
            </span>
          ))}
        </div>
      </div>
      <details className={styles.table}>
        <summary>Show as table</summary>
        <table>
          <thead>
            <tr>
              <th scope="col">Day</th>
              <th scope="col">Focus</th>
            </tr>
          </thead>
          <tbody>
            {week.days.map((d) => (
              <tr key={d.date}>
                <td>{formatDay(d.date, { weekday: 'long', day: 'numeric', month: 'short' })}</td>
                <td className="tabular">{formatMinutes(d.focusMinutes)}</td>
              </tr>
            ))}
          </tbody>
        </table>
      </details>
    </>
  )
}

/** Each goal is a labelled row, so colour never carries identity alone. */
function GoalBars({ week }: { week: WeekStats }) {
  if (week.goals.length === 0) return <p className={styles.empty}>No focus time to group yet.</p>
  const max = Math.max(...week.goals.map((g) => g.focusMinutes))
  return (
    <ul className={styles.goals}>
      {week.goals.map((g) => (
        <li key={g.goalId ?? 'none'} className={styles.goalRow}>
          <span className={styles.goalName} data-none={!g.goalId || undefined}>
            {g.title ?? 'No goal'}
          </span>
          <span className={styles.goalTrack}>
            <span className={styles.goalBar} style={{ width: `${(g.focusMinutes / max) * 100}%`, background: goalVar(g.color) }} />
          </span>
          <span className={`${styles.goalValue} tabular`}>{formatMinutes(g.focusMinutes)}</span>
        </li>
      ))}
    </ul>
  )
}
