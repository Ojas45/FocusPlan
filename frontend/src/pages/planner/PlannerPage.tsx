import { useEffect, useRef, useState, type DragEvent, type FormEvent, type KeyboardEvent } from 'react'
import { useDataChanged } from '../../lib/dataEvents'
import { Link } from 'react-router'
import { describeError } from '../../api/errors'
import { plannerApi, type Goal, type Task } from '../../api/planner'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { buttonClass } from '../../components/buttonStyles'
import { Spinner } from '../../components/Spinner'
import { goalVar } from '../../lib/goals'
import { addDays, formatDay, formatMinutes, todayIn, weekDays, weekStart } from '../../lib/dates'
import { TaskDialog } from '../tasks/TaskDialog'
import { GoalsPanel } from './GoalsPanel'
import { completeTask } from '../../sound/completeTask'
import styles from './PlannerPage.module.css'

type Editing = { task: Task | null; date: string }

function weekLabel(start: string): string {
  const end = addDays(start, 6)
  const sameMonth = start.slice(0, 7) === end.slice(0, 7)
  const from = formatDay(start, sameMonth ? { day: 'numeric' } : { day: 'numeric', month: 'short' })
  const to = formatDay(end, { day: 'numeric', month: 'short', year: 'numeric' })
  return `${from} – ${to}`
}

export function PlannerPage() {
  const { user } = useAuth()
  const [today] = useState(() => todayIn(user?.timezone ?? 'UTC'))
  const [start, setStart] = useState(() => weekStart(today))
  const [tasks, setTasks] = useState<Task[] | null>(null)
  const [goals, setGoals] = useState<Goal[]>([])
  const [error, setError] = useState<string | null>(null)
  const [editing, setEditing] = useState<Editing | null>(null)
  const [dropTarget, setDropTarget] = useState<string | null>(null)
  const days = weekDays(start)
  const end = days[6]

  useEffect(() => {
    let cancelled = false
    plannerApi
      .tasks(start, end)
      .then((t) => !cancelled && setTasks(t))
      .catch((e) => !cancelled && setError(describeError(e).message))
    return () => {
      cancelled = true
    }
  }, [start, end])

  useEffect(() => {
    plannerApi.goals(true).then(setGoals).catch((e) => setError(describeError(e).message))
  }, [])

  useDataChanged(() => {
    plannerApi.tasks(start, end).then(setTasks).catch((e) => setError(describeError(e).message))
  })

  function goToWeek(newStart: string) {
    setTasks(null)
    setError(null)
    setStart(newStart)
  }

  /** Puts a saved task in its place, or drops it if it moved out of this week. */
  function upsert(task: Task) {
    setTasks((list) => {
      if (!list) return list
      const rest = list.filter((t) => t.id !== task.id)
      return task.plannedDate >= start && task.plannedDate <= end ? [...rest, task] : rest
    })
  }

  async function run(action: () => Promise<Task>) {
    setError(null)
    try {
      upsert(await action())
    } catch (e) {
      setError(describeError(e).message)
      // Reload so the board matches the server after a failed optimistic change.
      plannerApi.tasks(start, end).then(setTasks).catch(() => {})
    }
  }

  function move(taskId: string, date: string) {
    const task = tasks?.find((t) => t.id === taskId)
    if (!task || task.plannedDate === date) return
    upsert({ ...task, plannedDate: date, position: Number.MAX_SAFE_INTEGER })
    void run(() => plannerApi.moveTask(taskId, date))
  }

  const goalById = new Map(goals.map((g) => [g.id, g]))
  const byDay = new Map<string, Task[]>(days.map((d) => [d, []]))
  for (const t of tasks ?? []) byDay.get(t.plannedDate)?.push(t)
  for (const list of byDay.values()) list.sort((a, b) => a.position - b.position || a.createdAt.localeCompare(b.createdAt))

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div>
          <h1 className={styles.title}>Planner</h1>
          <p className={styles.range}>
            <time dateTime={start}>{weekLabel(start)}</time>
          </p>
        </div>
        <div className={styles.headerActions}>
          <Link to="/planner/breakdown" className={buttonClass('ghost')}>
            Break down a goal
          </Link>
        <nav className={styles.weekNav} aria-label="Week">
          <Button variant="ghost" onClick={() => goToWeek(addDays(start, -7))} aria-label="Previous week">
            Previous
          </Button>
          <Button variant="ghost" onClick={() => goToWeek(weekStart(today))} disabled={start === weekStart(today)}>
            This week
          </Button>
          <Button variant="ghost" onClick={() => goToWeek(addDays(start, 7))} aria-label="Next week">
            Next
          </Button>
        </nav>
        </div>
      </header>

      {error && <Alert>{error}</Alert>}

      <div className={styles.week} aria-busy={tasks === null || undefined}>
        {days.map((day) => {
          const list = byDay.get(day) ?? []
          const estimate = list.filter((t) => t.status !== 'SKIPPED').reduce((sum, t) => sum + (t.estimatedMinutes ?? 0), 0)
          return (
            <section
              key={day}
              className={styles.day}
              data-today={day === today || undefined}
              data-past={day < today || undefined}
              data-drop={dropTarget === day || undefined}
              aria-label={formatDay(day, { weekday: 'long', day: 'numeric', month: 'long' })}
              onDragOver={(e: DragEvent) => {
                if (!e.dataTransfer.types.includes('application/x-focusplan-task')) return
                e.preventDefault()
                e.dataTransfer.dropEffect = 'move'
                setDropTarget(day)
              }}
              onDragLeave={(e: DragEvent) => {
                if (!e.currentTarget.contains(e.relatedTarget as Node)) setDropTarget(null)
              }}
              onDrop={(e: DragEvent) => {
                e.preventDefault()
                setDropTarget(null)
                const id = e.dataTransfer.getData('application/x-focusplan-task')
                if (id) move(id, day)
              }}
            >
              <header className={styles.dayHeader}>
                <span className={styles.weekday}>{formatDay(day, { weekday: 'short' })}</span>
                <span className={styles.dayNumber}>{formatDay(day, { day: 'numeric' })}</span>
                {estimate > 0 && <span className={styles.dayTotal}>{formatMinutes(estimate)}</span>}
              </header>

              {tasks === null ? (
                day === days[0] && <Spinner label="Loading week" />
              ) : (
                <ul className={styles.cards}>
                  {list.map((task) => (
                    <PlannerCard
                      key={task.id}
                      task={task}
                      goal={task.goalId ? goalById.get(task.goalId) : undefined}
                      onOpen={() => setEditing({ task, date: day })}
                      onToggle={() => run(() => (task.status === 'TODO' ? completeTask(task.id) : plannerApi.setStatus(task.id, 'reopen')))}
                    />
                  ))}
                </ul>
              )}

              <QuickAdd
                date={day}
                onAdd={async (title) => {
                  try {
                    upsert(await plannerApi.createTask({ title, plannedDate: day }))
                    return true
                  } catch (e) {
                    setError(describeError(e).message)
                    return false
                  }
                }}
              />
            </section>
          )
        })}
      </div>
      <p className={styles.hint}>Drag a task to another day to move it, or open it to change the day, estimate or goal.</p>

      <GoalsPanel
        goals={goals}
        onChange={(goal, removed) =>
          setGoals((list) => (removed ? list.filter((g) => g.id !== goal.id) : list.some((g) => g.id === goal.id) ? list.map((g) => (g.id === goal.id ? goal : g)) : [...list, goal]))
        }
        onGoalDeleted={(goalId) =>
          setTasks((list) => list?.map((t) => (t.goalId === goalId ? { ...t, goalId: undefined } : t)) ?? list)
        }
      />

      {editing && (
        <TaskDialog
          task={editing.task}
          date={editing.date}
          goals={goals}
          onClose={() => setEditing(null)}
          onSaved={upsert}
          onDeleted={(id) => setTasks((list) => list?.filter((t) => t.id !== id) ?? list)}
        />
      )}
    </div>
  )
}

function PlannerCard({ task, goal, onOpen, onToggle }: { task: Task; goal?: Goal; onOpen: () => void; onToggle: () => void }) {
  const [dragging, setDragging] = useState(false)
  return (
    <li
      className={styles.card}
      data-status={task.status.toLowerCase()}
      data-dragging={dragging || undefined}
      style={{ borderLeftColor: goalVar(goal?.color) }}
      draggable={task.status === 'TODO'}
      onDragStart={(e) => {
        e.dataTransfer.setData('application/x-focusplan-task', task.id)
        e.dataTransfer.effectAllowed = 'move'
        setDragging(true)
      }}
      onDragEnd={() => setDragging(false)}
    >
      <button
        type="button"
        className={styles.cardCheck}
        role="checkbox"
        aria-checked={task.status === 'DONE'}
        aria-label={task.status === 'TODO' ? `Mark ${task.title} done` : `Reopen ${task.title}`}
        onClick={onToggle}
      />
      <button type="button" className={styles.cardBody} onClick={onOpen}>
        <span className={styles.cardTitle}>{task.title}</span>
        {(task.estimatedMinutes || goal) && (
          <span className={styles.cardMeta}>
            {task.estimatedMinutes ? formatMinutes(task.estimatedMinutes) : null}
            {task.estimatedMinutes && goal ? ' · ' : null}
            {goal?.title}
          </span>
        )}
      </button>
    </li>
  )
}

function QuickAdd({ date, onAdd }: { date: string; onAdd: (title: string) => Promise<boolean> }) {
  const [open, setOpen] = useState(false)
  const [title, setTitle] = useState('')
  const [saving, setSaving] = useState(false)
  const input = useRef<HTMLInputElement>(null)

  useEffect(() => {
    if (open) input.current?.focus()
  }, [open])

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!title.trim() || saving) return
    setSaving(true)
    const ok = await onAdd(title.trim())
    setSaving(false)
    if (ok) {
      setTitle('')
      input.current?.focus()
    }
  }

  if (!open) {
    return (
      <button type="button" className={styles.addButton} onClick={() => setOpen(true)}>
        <span aria-hidden="true">+</span> Add task
        <span className={styles.srOnly}> on {formatDay(date, { weekday: 'long', day: 'numeric', month: 'long' })}</span>
      </button>
    )
  }
  return (
    <form className={styles.addForm} onSubmit={submit}>
      <input
        ref={input}
        className={styles.addInput}
        value={title}
        onChange={(e) => setTitle(e.target.value)}
        onKeyDown={(e: KeyboardEvent) => {
          if (e.key === 'Escape') {
            setTitle('')
            setOpen(false)
          }
        }}
        onBlur={() => !title.trim() && setOpen(false)}
        placeholder="Task name"
        aria-label={`New task on ${formatDay(date, { weekday: 'long', day: 'numeric', month: 'long' })}`}
        maxLength={300}
        disabled={saving}
      />
    </form>
  )
}
