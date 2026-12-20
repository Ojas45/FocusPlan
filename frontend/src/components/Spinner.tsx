import styles from './Spinner.module.css'

export function Spinner({ label = 'Loading' }: { label?: string }) {
  return <span className={styles.spinner} role="status" aria-label={label} />
}

export function FullPageSpinner() {
  return (
    <div className={styles.fullPage}>
      <Spinner />
    </div>
  )
}
