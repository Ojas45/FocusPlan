import styles from './Logo.module.css'

/** Three stacked time blocks of different lengths: a planned day in miniature. */
export function Logo() {
  return (
    <span className={styles.logo}>
      <svg className={styles.mark} viewBox="0 0 20 20" aria-hidden="true">
        <rect x="2" y="3" width="10" height="3.6" rx="1.2" className={styles.barPlan} />
        <rect x="5" y="8.2" width="13" height="3.6" rx="1.2" className={styles.barFocus} />
        <rect x="2" y="13.4" width="7" height="3.6" rx="1.2" className={styles.barBreak} />
      </svg>
      FocusPlan
    </span>
  )
}
