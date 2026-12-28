import type { BlockKind } from './sampleDay'
import styles from './WeekRibbon.module.css'

/** [title, kind, minutes]; a null kind is free time. */
const WEEK: [string, BlockKind | null, number][] = [
  ['Plan the week', 'plan', 45], ['Draft the proposal', 'focus', 120], ['', null, 30], ['Team stand-up', 'meeting', 60],
  ['Lunch', 'break', 60], ['Review notes', 'focus', 90], ['', null, 45], ['Dentist', 'meeting', 60], ['Run', 'break', 60],
  ['', null, 60], ['Chapter 4', 'focus', 105], ['Call the bank', 'plan', 60], ['Design review', 'meeting', 75],
  ['', null, 30], ['Write release notes', 'focus', 120], ['Coffee with Sam', 'break', 75], ['Look back', 'plan', 45], ['', null, 60],
]

/** A made-up week drifting past the present. Decoration: it repeats nothing the page doesn't say. */
export function WeekRibbon() {
  return (
    <div className={styles.ribbon} aria-hidden="true">
      <div className={styles.track}>
        {[0, 1].map((copy) => (
          <div key={copy} className={styles.week}>
            {WEEK.map(([title, kind, minutes], i) => (
              <span key={i} className={`${styles.block} ${kind ? styles[kind] : ''}`} style={{ width: minutes * 2 }}>
                {title}
              </span>
            ))}
          </div>
        ))}
      </div>
      <span className={styles.now} />
    </div>
  )
}
