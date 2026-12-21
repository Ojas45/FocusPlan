import styles from './TempoMark.module.css'

/** Tempo's mark: a stopwatch emoji in a soft accent circle. Decorative; the name "Tempo" is always shown beside it. */
export function TempoMark({ size = 'md' }: { size?: 'sm' | 'md' | 'lg' }) {
  return (
    <span className={`${styles.mark} ${styles[size]}`} aria-hidden="true">
      ⏱️
    </span>
  )
}
