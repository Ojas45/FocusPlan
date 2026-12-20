import { useState, type FormEvent } from 'react'
import { describeError } from '../../api/errors'
import { GOAL_COLORS, plannerApi, type Goal, type GoalColor } from '../../api/planner'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { TextField } from '../../components/Field'
import { GoalDot } from '../../components/GoalDot'
import { GOAL_COLOR_LABELS, goalVar } from '../../lib/goals'
import styles from './GoalsPanel.module.css'

type Props = {
  goals: Goal[]
  onChange: (goal: Goal, removed?: boolean) => void
  onGoalDeleted: (goalId: string) => void
}

export function GoalsPanel({ goals, onChange, onGoalDeleted }: Props) {
  const [editing, setEditing] = useState<Goal | 'new' | null>(null)
  const [showArchived, setShowArchived] = useState(false)
  const active = goals.filter((g) => !g.archived)
  const archived = goals.filter((g) => g.archived)

  return (
    <section className={styles.panel} aria-labelledby="goals-heading">
      <header className={styles.header}>
        <div>
          <h2 id="goals-heading" className={styles.title}>
            Goals
          </h2>
          <p className={styles.lede}>Link tasks to a goal to see where your focus time goes each week.</p>
        </div>
        <Button variant="ghost" onClick={() => setEditing('new')}>
          New goal
        </Button>
      </header>

      {active.length === 0 ? (
        <p className={styles.empty}>No goals yet. A goal is anything bigger than a task, like “Ship v1” or “Learn Spanish”.</p>
      ) : (
        <ul className={styles.list}>
          {active.map((g) => (
            <li key={g.id}>
              <button type="button" className={styles.goal} onClick={() => setEditing(g)}>
                <GoalDot color={g.color} />
                {g.title}
              </button>
            </li>
          ))}
        </ul>
      )}

      {archived.length > 0 && (
        <div className={styles.archived}>
          <button type="button" className={styles.link} onClick={() => setShowArchived((v) => !v)} aria-expanded={showArchived}>
            {showArchived ? 'Hide' : 'Show'} archived ({archived.length})
          </button>
          {showArchived && (
            <ul className={styles.list}>
              {archived.map((g) => (
                <li key={g.id}>
                  <button type="button" className={styles.goal} data-archived onClick={() => setEditing(g)}>
                    <GoalDot color={g.color} />
                    {g.title}
                  </button>
                </li>
              ))}
            </ul>
          )}
        </div>
      )}

      {editing && (
        <GoalDialog
          goal={editing === 'new' ? null : editing}
          onClose={() => setEditing(null)}
          onSaved={(g) => onChange(g)}
          onDeleted={(g) => {
            onChange(g, true)
            onGoalDeleted(g.id)
          }}
        />
      )}
    </section>
  )
}

function GoalDialog({
  goal,
  onClose,
  onSaved,
  onDeleted,
}: {
  goal: Goal | null
  onClose: () => void
  onSaved: (goal: Goal) => void
  onDeleted: (goal: Goal) => void
}) {
  const [title, setTitle] = useState(goal?.title ?? '')
  const [color, setColor] = useState<GoalColor>(goal?.color ?? 'petrol')
  const [archived, setArchived] = useState(goal?.archived ?? false)
  const [confirmDelete, setConfirmDelete] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [titleError, setTitleError] = useState<string>()
  const [saving, setSaving] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!title.trim()) {
      setTitleError('Give the goal a name.')
      return
    }
    setSaving(true)
    try {
      const input = { title: title.trim(), color, archived }
      onSaved(goal ? await plannerApi.updateGoal(goal.id, input) : await plannerApi.createGoal(input))
      onClose()
    } catch (err) {
      const info = describeError(err)
      setError(info.message || null)
      setTitleError(info.fieldErrors.title)
      setSaving(false)
    }
  }

  async function remove() {
    if (!goal) return
    setSaving(true)
    try {
      await plannerApi.deleteGoal(goal.id)
      onDeleted(goal)
      onClose()
    } catch (err) {
      setError(describeError(err).message)
      setSaving(false)
    }
  }

  return (
    <Dialog title={goal ? 'Edit goal' : 'New goal'} onClose={onClose}>
      <form className={styles.form} onSubmit={submit} noValidate>
        {error && <Alert>{error}</Alert>}
        <TextField label="Goal" value={title} onChange={(e) => setTitle(e.target.value)} maxLength={200} error={titleError} autoComplete="off" />
        <fieldset className={styles.colors}>
          <legend className={styles.legend}>Colour</legend>
          {GOAL_COLORS.map((c) => (
            <label key={c} className={styles.swatch} style={{ background: goalVar(c) }} title={GOAL_COLOR_LABELS[c]}>
              <input type="radio" name="goal-color" value={c} checked={color === c} onChange={() => setColor(c)} aria-label={GOAL_COLOR_LABELS[c]} />
            </label>
          ))}
        </fieldset>
        {goal && (
          <label className={styles.checkbox}>
            <input type="checkbox" checked={archived} onChange={(e) => setArchived(e.target.checked)} />
            Archived (hidden when picking a goal for a task)
          </label>
        )}
        {confirmDelete && (
          <Alert tone="info">Delete “{goal?.title}”? Its tasks stay, without a goal. This can’t be undone.</Alert>
        )}
        <div className={styles.actions}>
          {goal &&
            (confirmDelete ? (
              <Button type="button" variant="ghost" className={styles.delete} onClick={remove} disabled={saving}>
                Delete goal
              </Button>
            ) : (
              <Button type="button" variant="ghost" className={styles.delete} onClick={() => setConfirmDelete(true)}>
                Delete
              </Button>
            ))}
          <Button type="button" variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" loading={saving}>
            {goal ? 'Save goal' : 'Add goal'}
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
