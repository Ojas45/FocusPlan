import { useSequence } from './useSequence'
import styles from './PlanDemo.module.css'

const START = 9 * 60
const END = 17 * 60
const HOURS = [9, 11, 13, 15, 17]
/** 0 empty, 1-3 meetings arrive, 4-6 tasks are placed, 7 a new meeting lands, 8 the plan moves out of its way. */
const DELAYS = [700, 420, 420, 1100, 550, 550, 2200, 1100] as const

type Item = { title: string; kind: 'meeting' | 'plan'; from: number; minutes: number; at: number; movesTo?: number; short?: boolean }
const time = (h: number, m = 0) => h * 60 + m

const ITEMS: Item[] = [
  { title: 'Team stand-up', kind: 'meeting', from: time(9, 30), minutes: 30, at: 1 },
  { title: 'Lunch with Sam', kind: 'meeting', from: time(12), minutes: 60, at: 2 },
  { title: 'Dentist', kind: 'meeting', from: time(15), minutes: 45, at: 3 },
  { title: 'Draft the proposal', kind: 'plan', from: time(10), minutes: 90, at: 4, movesTo: time(13) },
  { title: 'Review notes', kind: 'plan', from: time(13), minutes: 60, at: 5, movesTo: time(16) },
  { title: 'Call the bank', kind: 'plan', from: time(14, 15), minutes: 30, at: 6, movesTo: time(14, 30) },
  { title: 'Client call', kind: 'meeting', from: time(10, 15), minutes: 60, at: 7 },
]

const STATUS = [
  'An empty day.',
  'Your meetings arrive from your calendar.',
  'Your meetings arrive from your calendar.',
  'Your meetings arrive from your calendar.',
  'Tasks slot into the time that’s left.',
  'Tasks slot into the time that’s left.',
  'Tasks slot into the time that’s left.',
  'A new meeting lands on your plan.',
  'The plan moves around it.',
]

const clock = (m: number) => `${String(Math.floor(m / 60)).padStart(2, '0')}:${String(m % 60).padStart(2, '0')}`
const percent = (m: number) => `${((m - START) / (END - START)) * 100}%`

/** A made-up day being planned: meetings come in, tasks fill the gaps, and a late meeting pushes the plan along. */
export function PlanDemo() {
  const { ref, step, replay } = useSequence<HTMLDivElement>(DELAYS)
  return (
    <div className={styles.demo}>
      <div
        ref={ref}
        role="img"
        aria-label="Example: meetings arrive from a calendar, tasks fill the free time, and the plan moves when a new meeting appears"
      >
        <p className={styles.status} aria-hidden="true" key={STATUS[step]}>
          {STATUS[step]}
        </p>
        <div className={styles.grid} aria-hidden="true">
          {HOURS.map((h) => (
            <span key={h} className={styles.hour} style={{ top: percent(h * 60) }}>
              {clock(h * 60)}
            </span>
          ))}
          <div className={styles.column}>
            {ITEMS.map((item) => {
              const from = step >= 8 && item.movesTo !== undefined ? item.movesTo : item.from
              return (
                <div
                  key={item.title}
                  className={styles.block}
                  data-kind={item.kind}
                  data-shown={step >= item.at}
                  data-under={(step === 7 && item.title === 'Draft the proposal') || undefined}
                  style={{ top: percent(from), height: `${(item.minutes / (END - START)) * 100}%` }}
                >
                  <span className={styles.title}>{item.title}</span>
                  <span className={styles.time}>{clock(from)}</span>
                </div>
              )
            })}
          </div>
        </div>
      </div>
      <button type="button" className={styles.replay} onClick={replay}>
        Play again
      </button>
    </div>
  )
}
