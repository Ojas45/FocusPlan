import { useEffect, useState } from 'react'
import { prefersStill, useInView } from '../../demos/useSequence'
import { formatMinutes } from '../../lib/dates'
import styles from './WeekChart.module.css'

/** Minutes planned and focused on each day of a made-up week. */
const WEEK = [
  { day: 'Mon', planned: 240, focused: 150 },
  { day: 'Tue', planned: 240, focused: 190 },
  { day: 'Wed', planned: 200, focused: 185 },
  { day: 'Thu', planned: 210, focused: 200 },
  { day: 'Fri', planned: 150, focused: 145 },
]
const MOST = 240
const PLANNED = WEEK.reduce((sum, d) => sum + d.planned, 0)
const FOCUSED = WEEK.reduce((sum, d) => sum + d.focused, 0)
const COUNT_MS = 1100

/** Planned against focused time for an example week. The bars grow and the total counts up when it scrolls into view. */
export function WeekChart() {
  const { ref, inView } = useInView<HTMLDivElement>()
  const [part, setPart] = useState(prefersStill() ? 1 : 0)
  const [seen, setSeen] = useState(inView)
  if (inView && !seen) setSeen(true)

  useEffect(() => {
    if (!seen || prefersStill()) return
    let frame = 0
    const start = performance.now()
    const tick = (now: number) => {
      const t = Math.min(Math.max(now - start, 0) / COUNT_MS, 1)
      setPart(1 - (1 - t) ** 3)
      if (t < 1) frame = requestAnimationFrame(tick)
    }
    frame = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(frame)
  }, [seen])

  return (
    <div
      ref={ref}
      className={styles.chart}
      role="img"
      aria-label={`Example week: ${formatMinutes(FOCUSED)} focused of ${formatMinutes(PLANNED)} planned, closest on Friday`}
    >
      <p className={styles.total} aria-hidden="true">
        <strong>{formatMinutes(Math.round(FOCUSED * part))}</strong> focused of {formatMinutes(PLANNED)} planned
      </p>
      <div className={styles.days} data-seen={seen} aria-hidden="true">
        {WEEK.map((d, i) => (
          <div key={d.day} className={styles.day} style={{ ['--i' as string]: i }}>
            <div className={styles.bars}>
              <span className={styles.planned} style={{ height: `${(d.planned / MOST) * 100}%` }} />
              <span className={styles.focused} style={{ height: `${(d.focused / MOST) * 100}%` }} />
            </div>
            {d.day}
          </div>
        ))}
      </div>
      <p className={styles.legend} aria-hidden="true">
        <span data-kind="planned">Planned</span>
        <span data-kind="focused">Focused</span>
      </p>
    </div>
  )
}
