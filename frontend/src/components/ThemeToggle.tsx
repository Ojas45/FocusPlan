import { useTheme, type ThemePreference } from '../theme/themeContext'
import { MoonIcon, SunIcon, SystemIcon } from './icons'
import styles from './ThemeToggle.module.css'

const OPTIONS: { value: ThemePreference; label: string; Icon: typeof SunIcon }[] = [
  { value: 'light', label: 'Light', Icon: SunIcon },
  { value: 'dark', label: 'Dark', Icon: MoonIcon },
  { value: 'system', label: 'System', Icon: SystemIcon },
]

/** Three-way light / dark / system switch. `compact` shows icons only. */
export function ThemeToggle({ compact = false }: { compact?: boolean }) {
  const { preference, setPreference } = useTheme()
  return (
    <div className={styles.group} role="radiogroup" aria-label="Theme">
      {OPTIONS.map(({ value, label, Icon }) => (
        <button
          key={value}
          type="button"
          role="radio"
          aria-checked={preference === value}
          aria-label={compact ? label : undefined}
          title={label}
          className={styles.option}
          onClick={() => setPreference(value)}
        >
          <Icon width={15} height={15} />
          {!compact && <span>{label}</span>}
        </button>
      ))}
    </div>
  )
}
