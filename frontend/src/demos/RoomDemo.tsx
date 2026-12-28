import { useEffect, useState } from 'react'
import { formatClock } from '../lib/dates'
import { prefersStill, useSequence } from './useSequence'
import styles from './RoomDemo.module.css'

const DELAYS = [900, 1600, 1600, 2600] as const
const TOTAL = 25 * 60
const R = 20
const AROUND = 2 * Math.PI * R

/** Made-up people: who is in the room and focusing at each step, and how long they have left. */
const PEOPLE = [
  { name: 'Maya', task: 'Chapter 4', left: 14 * 60 + 20, joins: 0, focuses: 0 },
  { name: 'Leo', task: 'Tax return', left: TOTAL, joins: 0, focuses: 2 },
  { name: 'Sam', task: 'Essay outline', left: TOTAL, joins: 1, focuses: 3 },
]

/** An example focus room: people arrive, start their timers, and work side by side. */
export function RoomDemo() {
  const { ref, step } = useSequence<HTMLDivElement>(DELAYS, 9000)
  const [seconds, setSeconds] = useState(0)
  useEffect(() => {
    if (prefersStill()) return
    const id = window.setInterval(() => setSeconds((s) => (s + 1) % 600), 1000)
    return () => window.clearInterval(id)
  }, [])
  const focusing = PEOPLE.filter((p) => step >= p.focuses).length

  return (
    <div ref={ref} className={styles.room} role="img" aria-label="An example room where three people focus side by side">
      <p className={styles.title} aria-hidden="true">
        Evening study room <span>{focusing} focusing</span>
      </p>
      <ul className={styles.people} aria-hidden="true">
        {PEOPLE.map((p) => {
          const on = step >= p.focuses
          const left = on ? p.left - seconds : TOTAL
          return (
            <li key={p.name} data-here={step >= p.joins}>
              <span className={styles.face}>
                <svg viewBox="0 0 48 48">
                  <circle cx="24" cy="24" r={R} className={styles.ringBack} />
                  {on && (
                    <circle
                      cx="24"
                      cy="24"
                      r={R}
                      className={styles.ring}
                      strokeDasharray={AROUND}
                      strokeDashoffset={AROUND * (1 - left / TOTAL)}
                    />
                  )}
                </svg>
                {p.name.charAt(0)}
              </span>
              <span className={styles.who}>
                <strong>{p.name}</strong>
                <span>{on ? p.task : 'In the room'}</span>
              </span>
              <span className={styles.left}>{on ? formatClock(left) : ''}</span>
            </li>
          )
        })}
      </ul>
    </div>
  )
}
