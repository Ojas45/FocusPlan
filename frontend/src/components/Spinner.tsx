import type { ReactNode } from 'react'
import styles from './Spinner.module.css'

export function Spinner({ label = 'Loading' }: { label?: string }) {
  return <span className={styles.spinner} role="status" aria-label={label} />
}

export function FullPageSpinner({ children }: { children?: ReactNode }) {
  return (
    <div className={styles.fullPage}>
      <Spinner />
      <p className={styles.message} aria-live="polite">
        {children}
      </p>
    </div>
  )
}
