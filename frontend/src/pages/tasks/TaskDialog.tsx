import { useState, type FormEvent } from 'react'
import { describeError } from '../../api/errors'
import { plannerApi, PRIORITIES, PRIORITY_LABELS, type Goal, type Priority, type Task, type TaskInput } from '../../api/planner'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { SelectField, TextField } from '../../components/Field'
import { describeMinutes, parseMinutes } from '../../lib/minutes'
import styles from './TaskDialog.module.css'

type Props = {
  /** Edit this task, or create a new one when null. */
  task: Task | null
  /** Default day for a new task. */
  date: string
  goals: Goal[]
  onClose: () => void
  onSaved: (task: Task) => void
  onDeleted?: (id: string) => void
}

const ESTIMATES = [15, 25, 30, 45, 60, 90, 120]
/** The backend's limit for an estimate: one day. */
const MAX_ESTIMATE = 1440
const CUSTOM = 'custom'

export function TaskDialog({ task, date, goals, onClose, onSaved, onDeleted }: Props) {
  const [title, setTitle] = useState(task?.title ?? '')
  const [notes, setNotes] = useState(task?.notes ?? '')
  const [plannedDate, setPlannedDate] = useState(task?.plannedDate ?? date)
  const initial = task?.estimatedMinutes ?? null
  // A preset's minutes, '' for none, or CUSTOM with the typed value in customEstimate.
  const [estimate, setEstimate] = useState(
    initial === null ? '' : ESTIMATES.includes(initial) ? String(initial) : CUSTOM,
  )
  const [customEstimate, setCustomEstimate] = useState(
    initial !== null && !ESTIMATES.includes(initial) ? String(initial) : '',
  )
  const [goalId, setGoalId] = useState(task?.goalId ?? '')
  const [priority, setPriority] = useState<Priority>(task?.priority ?? 'MEDIUM')
  const [deadline, setDeadline] = useState(task?.deadline ?? '')
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [saving, setSaving] = useState(false)

  const visibleGoals = goals.filter((g) => !g.archived || g.id === task?.goalId)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!title.trim()) {
      setFieldErrors({ title: 'Give the task a name.' })
      return
    }
    let estimatedMinutes: number | null = estimate && estimate !== CUSTOM ? Number(estimate) : null
    if (estimate === CUSTOM) {
      estimatedMinutes = parseMinutes(customEstimate, MAX_ESTIMATE)
      if (estimatedMinutes === null) {
        setFieldErrors({ estimatedMinutes: 'Enter minutes from 1 to 1440, like 40 or 1h 30.' })
        return
      }
    }
    const input: TaskInput = {
      title: title.trim(),
      notes: notes.trim() || null,
      plannedDate,
      estimatedMinutes,
      goalId: goalId || null,
      priority,
      deadline: deadline || null,
    }
    setSaving(true)
    setError(null)
    try {
      const saved = task ? await plannerApi.updateTask(task.id, input) : await plannerApi.createTask(input)
      onSaved(saved)
      onClose()
    } catch (err) {
      const info = describeError(err)
      setError(info.message || null)
      setFieldErrors(info.fieldErrors)
      setSaving(false)
    }
  }

  async function remove() {
    if (!task || !onDeleted) return
    setSaving(true)
    try {
      await plannerApi.deleteTask(task.id)
      onDeleted(task.id)
      onClose()
    } catch (err) {
      setError(describeError(err).message)
      setSaving(false)
    }
  }

  return (
    <Dialog title={task ? 'Edit task' : 'New task'} onClose={onClose}>
      <form className={styles.form} onSubmit={submit} noValidate>
        {error && <Alert>{error}</Alert>}
        <TextField
          label="Task"
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          maxLength={300}
          error={fieldErrors.title}
          autoComplete="off"
        />
        <div className={styles.row}>
          <TextField
            label="Day"
            type="date"
            value={plannedDate}
            onChange={(e) => setPlannedDate(e.target.value)}
            error={fieldErrors.plannedDate}
            required
          />
          <SelectField
            label="Estimate"
            value={estimate}
            onChange={(e) => setEstimate(e.target.value)}
            error={estimate === CUSTOM ? undefined : fieldErrors.estimatedMinutes}
          >
            <option value="">None</option>
            {ESTIMATES.map((m) => (
              <option key={m} value={m}>
                {describeMinutes(m)}
              </option>
            ))}
            <option value={CUSTOM}>Custom…</option>
          </SelectField>
        </div>
        {estimate === CUSTOM && (
          <TextField
            label="Estimate in minutes"
            value={customEstimate}
            onChange={(e) => {
              setCustomEstimate(e.target.value)
              setFieldErrors((errors) => ({ ...errors, estimatedMinutes: '' }))
            }}
            inputMode="text"
            placeholder="e.g. 40 or 1h 30"
            hint={
              parseMinutes(customEstimate, MAX_ESTIMATE) !== null
                ? describeMinutes(parseMinutes(customEstimate, MAX_ESTIMATE)!)
                : 'Minutes, or hours and minutes. Up to 24 h.'
            }
            error={fieldErrors.estimatedMinutes}
            // Focus it when the user just picked Custom, not when the dialog opens on a custom estimate.
            autoFocus={initial === null || ESTIMATES.includes(initial)}
            autoComplete="off"
          />
        )}
        <div className={styles.row}>
          <SelectField label="Priority" value={priority} onChange={(e) => setPriority(e.target.value as Priority)}>
            {PRIORITIES.map((p) => (
              <option key={p} value={p}>
                {PRIORITY_LABELS[p]}
              </option>
            ))}
          </SelectField>
          <TextField
            label="Deadline"
            type="date"
            value={deadline}
            onChange={(e) => setDeadline(e.target.value)}
            hint="Optional. The scheduler plans it before this day."
          />
        </div>
        <SelectField label="Goal" value={goalId} onChange={(e) => setGoalId(e.target.value)}>
          <option value="">No goal</option>
          {visibleGoals.map((g) => (
            <option key={g.id} value={g.id}>
              {g.title}
            </option>
          ))}
        </SelectField>
        <div className={styles.notes}>
          <label htmlFor="task-notes" className={styles.label}>
            Notes
          </label>
          <textarea
            id="task-notes"
            className={styles.textarea}
            value={notes}
            onChange={(e) => setNotes(e.target.value)}
            rows={3}
            maxLength={5000}
          />
        </div>
        <div className={styles.actions}>
          {task && onDeleted && (
            <Button type="button" variant="ghost" className={styles.delete} onClick={remove} disabled={saving}>
              Delete
            </Button>
          )}
          <Button type="button" variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" loading={saving}>
            {task ? 'Save task' : 'Add task'}
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
