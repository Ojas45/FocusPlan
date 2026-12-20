import type { GoalColor } from '../api/planner'
import { goalVar } from '../lib/goals'
import styles from './GoalDot.module.css'

/** A small colour mark for a goal. Decorative: always pair it with the goal's name. */
export function GoalDot({ color, size = 10 }: { color?: GoalColor; size?: number }) {
  return (
    <span
      className={styles.dot}
      style={{ width: size, height: size, background: goalVar(color) }}
      aria-hidden="true"
    />
  )
}

