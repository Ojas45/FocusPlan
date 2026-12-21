import { useMemo, useState } from 'react'
import type { Heatmap, HeatmapDay } from '../../api/progress'
import { addDays, formatDay, formatMinutes, weekStart, type IsoDate } from '../../lib/dates'
import styles from './YearHeatmap.module.css'

const LEVELS = [0, 1, 25, 60, 120] as const
const LEVEL_LABELS = ['No focus', 'Under 25m', '25m to 1h', '1h to 2h', '2h or more']

function levelOf(minutes: number): number {
  let level = 0
  LEVELS.forEach((min, i) => {
    if (minutes >= min && min > 0) level = i
  })
  return level
}

function describe(date: IsoDate, day: HeatmapDay | undefined): string {
  const when = formatDay(date, { weekday: 'short', day: 'numeric', month: 'short' })
  if (!day || (day.focusMinutes === 0 && day.tasksCompleted === 0)) return `${when}: nothing logged`
  const parts = [`${formatMinutes(day.focusMinutes)} focused`]
  if (day.sessions) parts.push(`${day.sessions} ${day.sessions === 1 ? 'session' : 'sessions'}`)
  if (day.tasksCompleted) parts.push(`${day.tasksCompleted} ${day.tasksCompleted === 1 ? 'task' : 'tasks'} done`)
  return `${when}: ${parts.join(', ')}`
}

/**
 * A year of focus, one square per day, weeks as columns (Monday on top). One hue, darker for more minutes.
 * Hovering a day reads it out below the grid; screen readers get the same as a list of active days.
 */
export function YearHeatmap({ data, today }: { data: Heatmap; today: IsoDate }) {
  const byDate = useMemo(() => new Map(data.days.map((d) => [d.date, d])), [data])
  const [hovered, setHovered] = useState<IsoDate | null>(null)

  const first = `${data.year}-01-01`
  const last = `${data.year}-12-31`
  const weeks = useMemo(() => {
    const columns: IsoDate[][] = []
    for (let start = weekStart(first); start <= last; start = addDays(start, 7)) {
      columns.push(Array.from({ length: 7 }, (_, i) => addDays(start, i)))
    }
    return columns
  }, [first, last])

  // A month's label sits over the first week column that contains its 1st.
  const months = weeks.map((week) => {
    const firstOfMonth = week.find((d) => d.endsWith('-01') && d.startsWith(String(data.year)))
    return firstOfMonth ? formatDay(firstOfMonth, { month: 'short' }) : ''
  })

  return (
    <div className={styles.wrap}>
      <div className={styles.scroller}>
        <div className={styles.grid} style={{ ['--weeks' as string]: weeks.length }} aria-hidden="true">
          <span />
          {months.map((m, i) => (
            <span key={i} className={styles.month}>
              {m}
            </span>
          ))}
          {['Mon', '', 'Wed', '', 'Fri', '', ''].map((d, row) => (
            <div key={row} className={styles.row}>
              <span className={styles.weekday}>{d}</span>
              {weeks.map((week) => {
                const date = week[row]
                const inYear = date >= first && date <= last
                if (!inYear) return <span key={date} className={styles.outside} />
                const day = byDate.get(date)
                return (
                  <span
                    key={date}
                    className={styles.cell}
                    data-level={levelOf(day?.focusMinutes ?? 0)}
                    data-today={date === today || undefined}
                    data-future={date > today || undefined}
                    title={describe(date, day)}
                    onMouseEnter={() => setHovered(date)}
                    onMouseLeave={() => setHovered(null)}
                  />
                )
              })}
            </div>
          ))}
        </div>
      </div>

      <div className={styles.footer}>
        <p className={styles.readout} aria-hidden="true">
          {hovered ? describe(hovered, byDate.get(hovered)) : 'Point at a day to see it.'}
        </p>
        <div className={styles.legend} aria-hidden="true">
          <span>Less</span>
          {LEVEL_LABELS.map((label, i) => (
            <span key={label} className={styles.cell} data-level={i} title={label} />
          ))}
          <span>More</span>
        </div>
      </div>

      <ul className={styles.srOnly} aria-label={`Days with focus in ${data.year}`}>
        {data.days
          .filter((d) => d.focusMinutes > 0 || d.tasksCompleted > 0)
          .map((d) => (
            <li key={d.date}>{describe(d.date, d)}</li>
          ))}
      </ul>
    </div>
  )
}
