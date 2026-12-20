import { useState, type FormEvent } from 'react'
import { describeError } from '../../api/errors'
import { plannerApi, type Goal, type Task, type TaskInput } from '../../api/planner'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { SelectField, TextField } from '../../components/Field'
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

export function TaskDialog({ task, date, goals, onClose, onSaved, onDeleted }: Props) {
  const [title, setTitle] = useState(task?.title ?? '')
  const [notes, setNotes] = useState(task?.notes ?? '')
  const [plannedDate, setPlannedDate] = useState(task?.plannedDate ?? date)
  const [estimate, setEstimate] = useState(task?.estimatedMinutes ? String(task.estimatedMinutes) : '')
  const [goalId, setGoalId] = useState(task?.goalId ?? '')
  const [error, setError] = useState<string | null>(null)
  const [fieldErrors, setFieldErrors] = useState<Record<string, string>>({})
  const [saving, setSaving] = useState(false)

  // Keep a non-standard estimate selectable when editing.
  const estimates = task?.estimatedMinutes && !ESTIMATES.includes(task.estimatedMinutes)
    ? [...ESTIMATES, task.estimatedMinutes].sort((a, b) => a - b)
    : ESTIMATES
  const visibleGoals = goals.filter((g) => !g.archived || g.id === task?.goalId)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!title.trim()) {
      setFieldErrors({ title: 'Give the task a name.' })
      return
    }
    const input: TaskInput = {
      title: title.trim(),
      notes: notes.trim() || null,
      plannedDate,
      estimatedMinutes: estimate ? Number(estimate) : null,
      goalId: goalId || null,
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
          <SelectField label="Estimate" value={estimate} onChange={(e) => setEstimate(e.target.value)}>
            <option value="">None</option>
            {estimates.map((m) => (
              <option key={m} value={m}>
                {m < 60 ? `${m} min` : m % 60 === 0 ? `${m / 60} h` : `${Math.floor(m / 60)} h ${m % 60} min`}
              </option>
            ))}
          </SelectField>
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
