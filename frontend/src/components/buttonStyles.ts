import styles from './Button.module.css'

/** Button look for things that aren't <button>, such as router links. */
export function buttonClass(variant: 'primary' | 'ghost' = 'primary', extra?: string): string {
  return [styles.button, styles[variant], extra].filter(Boolean).join(' ')
}
