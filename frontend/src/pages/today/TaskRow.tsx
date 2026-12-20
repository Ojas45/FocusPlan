import { useEffect, useRef } from 'react'
import type { Goal, Task } from '../../api/planner'
import { GoalDot } from '../../components/GoalDot'
import { formatMinutes } from '../../lib/dates'
import styles from './TaskRow.module.css'

type Props = {
  task: Task
  goal?: Goal
  /** Whether a focus session is running on this task, another task, or none. */
  focusState: 'this' | 'other' | 'none'
  onToggle: () => void
  onEdit: () => void
  onStartFocus?: () => void
  onTomorrow?: () => void
  onSkip?: () => void
}

export function TaskRow({ task, goal, focusState, onToggle, onEdit, onStartFocus, onTomorrow, onSkip }: Props) {
  const menu = useRef<HTMLDetailsElement>(null)
  const done = task.status === 'DONE'
  const skipped = task.status === 'SKIPPED'
  useEffect(() => {
    const close = (e: Event) => {
      const el = menu.current
      if (!el?.open) return
      if (e instanceof KeyboardEvent ? e.key === 'Escape' : !el.contains(e.target as Node)) el.open = false
    }
    document.addEventListener('pointerdown', close)
    document.addEventListener('keydown', close)
    return () => {
      document.removeEventListener('pointerdown', close)
      document.removeEventListener('keydown', close)
    }
  }, [])
  const closeMenu = (fn?: () => void) => () => {
    menu.current?.removeAttribute('open')
    fn?.()
  }

  return (
    <li className={styles.row} data-status={task.status.toLowerCase()}>
      <button
        type="button"
        className={styles.check}
        role="checkbox"
        aria-checked={done}
        aria-label={done || skipped ? `Reopen ${task.title}` : `Mark ${task.title} done`}
        onClick={onToggle}
      >
        {done && (
          <svg viewBox="0 0 16 16" width="12" height="12" aria-hidden="true">
            <path d="M3 8.5l3 3 7-7" fill="none" stroke="currentColor" strokeWidth="2.2" strokeLinecap="round" strokeLinejoin="round" />
          </svg>
        )}
      </button>

      <div className={styles.body}>
        <button type="button" className={styles.title} onClick={onEdit}>
          {task.title}
        </button>
        <p className={styles.meta}>
          {skipped && <span>Skipped</span>}
          {task.estimatedMinutes && <span className="tabular">{formatMinutes(task.estimatedMinutes)}</span>}
          {goal && (
            <span className={styles.goal}>
              <GoalDot color={goal.color} size={8} />
              {goal.title}
            </span>
          )}
          {task.rolledOverCount > 0 && task.status === 'TODO' && (
            <span className={styles.carried}>
              Carried over {task.rolledOverCount === 1 ? 'once' : `${task.rolledOverCount} times`}
            </span>
          )}
        </p>
      </div>

      {task.status === 'TODO' && onStartFocus && (
        <div className={styles.actions}>
          {focusState === 'this' ? (
            <span className={styles.focusing}>In focus</span>
          ) : (
            <button
              type="button"
              className={styles.start}
              onClick={onStartFocus}
              disabled={focusState === 'other'}
              title={focusState === 'other' ? 'Finish the current focus session first' : undefined}
            >
              Start focus
            </button>
          )}
          <details ref={menu} className={styles.menu}>
            <summary aria-label={`More actions for ${task.title}`}>
              <svg viewBox="0 0 16 16" width="16" height="16" aria-hidden="true">
                <circle cx="3.5" cy="8" r="1.4" fill="currentColor" />
                <circle cx="8" cy="8" r="1.4" fill="currentColor" />
                <circle cx="12.5" cy="8" r="1.4" fill="currentColor" />
              </svg>
            </summary>
            <div className={styles.menuList}>
              <button type="button" onClick={closeMenu(onEdit)}>
                Edit
              </button>
              {onTomorrow && (
                <button type="button" onClick={closeMenu(onTomorrow)}>
                  Move to tomorrow
                </button>
              )}
              {onSkip && (
                <button type="button" onClick={closeMenu(onSkip)}>
                  Skip today
                </button>
              )}
            </div>
          </details>
        </div>
      )}
    </li>
  )
}
