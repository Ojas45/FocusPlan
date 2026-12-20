import { useEffect, useState } from 'react'
import { DAY_END_HOUR, DAY_START_HOUR, SAMPLE_DAY, toMinutes, type DayBlock } from './sampleDay'
import styles from './DayColumn.module.css'

const START = DAY_START_HOUR * 60
const END = DAY_END_HOUR * 60
const HOURS = Array.from({ length: DAY_END_HOUR - DAY_START_HOUR }, (_, i) => DAY_START_HOUR + i)

function offset(minutes: number): string {
  return `${((minutes - START) / (END - START)) * 100}%`
}

function minutesNow(date: Date): number {
  return date.getHours() * 60 + date.getMinutes()
}

function clock(minutes: number): string {
  return `${String(Math.floor(minutes / 60)).padStart(2, '0')}:${String(minutes % 60).padStart(2, '0')}`
}

function lowerFirst(text: string): string {
  return text.charAt(0).toLowerCase() + text.slice(1)
}

function status(now: number): string {
  const current = SAMPLE_DAY.find((b) => toMinutes(b.start) <= now && now < toMinutes(b.end))
  if (current) {
    const left = toMinutes(current.end) - now
    return `Right now: ${lowerFirst(current.title)}, ${left} ${left === 1 ? 'minute' : 'minutes'} left.`
  }
  const next = SAMPLE_DAY.find((b) => toMinutes(b.start) > now)
  if (next) return `Free until ${next.start}, then ${lowerFirst(next.title)}.`
  const first = SAMPLE_DAY[0]
  return `Done for today. Tomorrow starts at ${first.start} with ${lowerFirst(first.title)}.`
}

/** A sample time-blocked day, drawn like a calendar day view, with a live line at the visitor's time. */
export function DayColumn() {
  const [now, setNow] = useState(() => minutesNow(new Date()))

  useEffect(() => {
    const id = window.setInterval(() => setNow(minutesNow(new Date())), 30_000)
    return () => window.clearInterval(id)
  }, [])

  const nowVisible = now >= START && now < END

  return (
    <figure className={styles.figure}>
      <figcaption className={styles.caption} aria-live="polite">
        {status(now)}
      </figcaption>
      <div className={styles.grid}>
        <ol className={styles.hours} aria-hidden="true">
          {HOURS.map((h) => (
            <li key={h} style={{ top: offset(h * 60) }}>
              <span>{String(h).padStart(2, '0')}:00</span>
            </li>
          ))}
        </ol>
        <ol className={styles.blocks} aria-label="Example day">
          {SAMPLE_DAY.map((block) => (
            <Block key={block.start} block={block} active={toMinutes(block.start) <= now && now < toMinutes(block.end)} />
          ))}
        </ol>
        {nowVisible && (
          <div className={styles.now} style={{ top: offset(now) }}>
            <time className={styles.nowLabel}>{clock(now)}</time>
          </div>
        )}
      </div>
    </figure>
  )
}

function Block({ block, active }: { block: DayBlock; active: boolean }) {
  const start = toMinutes(block.start)
  const end = toMinutes(block.end)
  const compact = end - start <= 60
  return (
    <li
      className={`${styles.block} ${styles[block.kind]}`}
      data-compact={compact || undefined}
      data-active={active || undefined}
      style={{ top: offset(start), height: `calc(${offset(end)} - ${offset(start)})` }}
    >
      <span className={styles.title}>{block.title}</span>
      <time className={styles.time}>
        {block.start}–{block.end}
      </time>
    </li>
  )
}
