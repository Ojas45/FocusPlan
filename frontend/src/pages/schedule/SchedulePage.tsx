import { useCallback, useEffect, useState, type FormEvent } from 'react'
import { useDataChanged } from '../../lib/dataEvents'
import { Link } from 'react-router'
import { describeError } from '../../api/errors'
import { scheduleApi, type BlockKind, type PlannerSettings, type ScheduleResult, type TimeBlock } from '../../api/schedule'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { buttonClass } from '../../components/buttonStyles'
import { Dialog } from '../../components/Dialog'
import { SelectField, TextField } from '../../components/Field'
import { Spinner } from '../../components/Spinner'
import { addDays, formatDay, formatMinutes, todayIn } from '../../lib/dates'
import { formatTimeIn, localDateOf, minutesBetween, zonedToIso } from '../../lib/zonedTime'
import { PageHeader } from '../app/PageHeader'
import styles from './SchedulePage.module.css'

const DAYS = 7
const LIMITS = [60, 90, 120, 180, 240, 300, 360, 480]

const KIND_LABELS: Record<BlockKind, string> = { PLAN: 'Planned', BUSY: 'Busy', PREFERRED: 'Focus time' }

type Adding = Exclude<BlockKind, 'PLAN'>

export function SchedulePage() {
  const { user } = useAuth()
  const zone = user?.timezone ?? 'UTC'
  const [today] = useState(() => todayIn(zone))
  const last = addDays(today, DAYS - 1)
  const [blocks, setBlocks] = useState<TimeBlock[] | null>(null)
  const [settings, setSettings] = useState<PlannerSettings | null>(null)
  const [preview, setPreview] = useState<ScheduleResult | null>(null)
  const [planning, setPlanning] = useState(false)
  const [adding, setAdding] = useState<Adding | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)

  const load = useCallback(() => {
    scheduleApi
      .blocks(today, last)
      .then(setBlocks)
      .catch((e) => setError(describeError(e).message))
  }, [today, last])

  useDataChanged(load)

  useEffect(() => {
    load()
    scheduleApi
      .settings()
      .then(setSettings)
      .catch((e) => setError(describeError(e).message))
  }, [load])

  async function plan(dryRun: boolean) {
    setPlanning(true)
    setError(null)
    setNotice(null)
    try {
      const result = await scheduleApi.autoSchedule(DAYS, dryRun)
      if (dryRun) {
        setPreview(result)
      } else {
        setPreview(null)
        setNotice(
          result.blocks.length === 0
            ? 'Nothing needed planning.'
            : `Planned ${result.blocks.length} ${result.blocks.length === 1 ? 'block' : 'blocks'} of focus time.`,
        )
        load()
      }
    } catch (e) {
      setError(describeError(e).message)
    } finally {
      setPlanning(false)
    }
  }

  async function remove(block: TimeBlock) {
    setError(null)
    try {
      await scheduleApi.deleteBlock(block.id)
      setBlocks((list) => list?.filter((b) => b.id !== block.id) ?? list)
    } catch (e) {
      setError(describeError(e).message)
    }
  }

  const days = Array.from({ length: DAYS }, (_, i) => addDays(today, i))
  const byDay = new Map<string, TimeBlock[]>(days.map((d) => [d, []]))
  for (const b of blocks ?? []) byDay.get(localDateOf(b.startAt, zone))?.push(b)

  return (
    <div className={styles.page}>
      <PageHeader
        title="Schedule"
        subtitle="Mark when you're busy and when you like to focus, then let FocusPlan fit your tasks around it."
      />

      {error && <Alert>{error}</Alert>}
      {notice && <Alert tone="info">{notice}</Alert>}

      <div className={styles.toolbar}>
        <Button onClick={() => plan(true)} loading={planning && !preview}>
          Plan my week
        </Button>
        <Button variant="ghost" onClick={() => setAdding('BUSY')}>
          Add busy time
        </Button>
        <Button variant="ghost" onClick={() => setAdding('PREFERRED')}>
          Add focus time
        </Button>
        <Link to="/connections#calendars" className={buttonClass('ghost')}>
          Connect a calendar
        </Link>
      </div>

      {preview && (
        <PlanPreview
          result={preview}
          zone={zone}
          applying={planning}
          onApply={() => plan(false)}
          onCancel={() => setPreview(null)}
        />
      )}

      <div className={styles.layout}>
        <ol className={styles.days} aria-busy={blocks === null || undefined}>
          {blocks === null && <Spinner label="Loading schedule" />}
          {blocks !== null &&
            days.map((day) => {
              const list = (byDay.get(day) ?? []).sort((a, b) => a.startAt.localeCompare(b.startAt))
              const planned = list.filter((b) => b.kind === 'PLAN').reduce((sum, b) => sum + minutesBetween(b.startAt, b.endAt), 0)
              return (
                <li key={day} className={styles.day} data-today={day === today || undefined}>
                  <h2 className={styles.dayTitle}>
                    {day === today ? 'Today' : formatDay(day, { weekday: 'long' })}
                    <span className={styles.dayDate}>{formatDay(day, { day: 'numeric', month: 'short' })}</span>
                    {planned > 0 && (
                      <span className={styles.dayTotal}>
                        {formatMinutes(planned)}
                        {settings ? ` of ${formatMinutes(settings.dailyFocusLimitMinutes)}` : ''} planned
                      </span>
                    )}
                  </h2>
                  {list.length === 0 ? (
                    <p className={styles.free}>Free</p>
                  ) : (
                    <ul className={styles.blocks}>
                      {list.map((b) => (
                        <li key={b.id} className={styles.block} data-kind={b.kind.toLowerCase()}>
                          <span className={`${styles.time} tabular`}>
                            {formatTimeIn(b.startAt, zone)}–{formatTimeIn(b.endAt, zone)}
                          </span>
                          <span className={styles.blockTitle}>{b.title}</span>
                          <span className={styles.kind}>
                            {KIND_LABELS[b.kind]}
                            {b.auto ? ', by the scheduler' : b.calendarId ? ', from your calendar' : ''}
                          </span>
                          {!b.calendarId && (
                            <button
                              type="button"
                              className={styles.remove}
                              onClick={() => remove(b)}
                              aria-label={`Remove ${b.title} at ${formatTimeIn(b.startAt, zone)}`}
                            >
                              Remove
                            </button>
                          )}
                        </li>
                      ))}
                    </ul>
                  )}
                </li>
              )
            })}
        </ol>

        {settings && <SettingsForm settings={settings} onSaved={setSettings} />}
      </div>

      {adding && (
        <AddBlockDialog
          kind={adding}
          today={today}
          zone={zone}
          onClose={() => setAdding(null)}
          onAdded={(block) => {
            setBlocks((list) => (list ? [...list, block] : list))
            setAdding(null)
          }}
        />
      )}
    </div>
  )
}

function PlanPreview({
  result,
  zone,
  applying,
  onApply,
  onCancel,
}: {
  result: ScheduleResult
  zone: string
  applying: boolean
  onApply: () => void
  onCancel: () => void
}) {
  const late = new Set(result.lateTaskIds)
  const lateTitles = [...new Set(result.blocks.filter((b) => late.has(b.taskId)).map((b) => b.title))]
  const byDay = new Map<string, ScheduleResult['blocks']>()
  for (const b of result.blocks) {
    const day = localDateOf(b.startAt, zone)
    byDay.set(day, [...(byDay.get(day) ?? []), b])
  }
  const nothing = result.blocks.length === 0 && result.unplaced.length === 0

  return (
    <section className={styles.preview} aria-labelledby="preview-heading">
      <h2 id="preview-heading" className={styles.previewTitle}>
        {nothing ? 'Nothing to plan' : 'Here’s the plan'}
      </h2>
      <p className={styles.previewText}>
        {nothing
          ? 'Every task due this week already has time, or there are no tasks to do. Add tasks on the Planner first.'
          : `Deadlines first, then priority, within ${formatMinutes(result.dailyFocusLimitMinutes)} of focus a day. Your own blocks stay where they are.`}
      </p>

      {[...byDay.entries()].map(([day, list]) => (
        <div key={day} className={styles.previewDay}>
          <h3 className={styles.previewDayTitle}>{formatDay(day, { weekday: 'long', day: 'numeric', month: 'short' })}</h3>
          <ul className={styles.previewList}>
            {list.map((b) => (
              <li key={`${b.taskId}-${b.startAt}`}>
                <span className="tabular">
                  {formatTimeIn(b.startAt, zone)}–{formatTimeIn(b.endAt, zone)}
                </span>{' '}
                {b.title}
              </li>
            ))}
          </ul>
        </div>
      ))}

      {result.unplaced.length > 0 && (
        <Alert>
          Didn’t fit this week:{' '}
          {result.unplaced.map((u) => `${u.title} (${formatMinutes(u.minutesLeft)} left)`).join(', ')}. Raise your daily
          limit, add focus time, or move a deadline.
        </Alert>
      )}
      {lateTitles.length > 0 && <Alert>Planned after the deadline: {lateTitles.join(', ')}.</Alert>}

      <div className={styles.previewActions}>
        {!nothing && (
          <Button onClick={onApply} loading={applying}>
            Apply plan
          </Button>
        )}
        <Button variant="ghost" onClick={onCancel} disabled={applying}>
          {nothing ? 'Close' : 'Cancel'}
        </Button>
        {nothing && (
          <Link to="/planner" className={buttonClass('ghost')}>
            Open the planner
          </Link>
        )}
      </div>
    </section>
  )
}

function SettingsForm({ settings, onSaved }: { settings: PlannerSettings; onSaved: (s: PlannerSettings) => void }) {
  const [workStart, setWorkStart] = useState(settings.workStart)
  const [workEnd, setWorkEnd] = useState(settings.workEnd)
  const [limit, setLimit] = useState(settings.dailyFocusLimitMinutes)
  const [saving, setSaving] = useState(false)
  const [message, setMessage] = useState<{ tone: 'info' | 'danger'; text: string } | null>(null)
  const changed =
    workStart !== settings.workStart || workEnd !== settings.workEnd || limit !== settings.dailyFocusLimitMinutes
  const limits = LIMITS.includes(limit) ? LIMITS : [...LIMITS, limit].sort((a, b) => a - b)

  async function save(e: FormEvent) {
    e.preventDefault()
    if (workEnd <= workStart) {
      setMessage({ tone: 'danger', text: 'The working day must end after it starts.' })
      return
    }
    setSaving(true)
    setMessage(null)
    try {
      onSaved(await scheduleApi.saveSettings({ ...settings, workStart, workEnd, dailyFocusLimitMinutes: limit }))
      setMessage({ tone: 'info', text: 'Saved. Plan your week again to use it.' })
    } catch (err) {
      setMessage({ tone: 'danger', text: describeError(err).message })
    } finally {
      setSaving(false)
    }
  }

  return (
    <form className={styles.settings} onSubmit={save} aria-labelledby="settings-heading">
      <h2 id="settings-heading" className={styles.settingsTitle}>
        How the scheduler plans
      </h2>
      <div className={styles.hours}>
        <TextField label="Day starts" type="time" value={workStart} onChange={(e) => setWorkStart(e.target.value)} required />
        <TextField label="Day ends" type="time" value={workEnd} onChange={(e) => setWorkEnd(e.target.value)} required />
      </div>
      <SelectField
        label="Focus per day, at most"
        value={limit}
        onChange={(e) => setLimit(Number(e.target.value))}
        hint="Focus time outside these hours still counts."
      >
        {limits.map((m) => (
          <option key={m} value={m}>
            {formatMinutes(m)}
          </option>
        ))}
      </SelectField>
      {message && <Alert tone={message.tone}>{message.text}</Alert>}
      <Button type="submit" variant="ghost" loading={saving} disabled={!changed}>
        Save
      </Button>
    </form>
  )
}

function AddBlockDialog({
  kind,
  today,
  zone,
  onClose,
  onAdded,
}: {
  kind: Adding
  today: string
  zone: string
  onClose: () => void
  onAdded: (block: TimeBlock) => void
}) {
  const [title, setTitle] = useState(kind === 'BUSY' ? '' : 'Focus time')
  const [date, setDate] = useState(today)
  const [start, setStart] = useState(kind === 'BUSY' ? '10:00' : '09:00')
  const [end, setEnd] = useState(kind === 'BUSY' ? '11:00' : '11:00')
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!title.trim()) {
      setError(kind === 'BUSY' ? 'Say what you’re busy with, like “Lecture”.' : 'Give it a name.')
      return
    }
    if (end <= start) {
      setError('It has to end after it starts.')
      return
    }
    setSaving(true)
    setError(null)
    try {
      onAdded(
        await scheduleApi.createBlock({
          title: title.trim(),
          startAt: zonedToIso(date, start, zone),
          endAt: zonedToIso(date, end, zone),
          kind,
        }),
      )
    } catch (err) {
      setError(describeError(err).message)
      setSaving(false)
    }
  }

  return (
    <Dialog title={kind === 'BUSY' ? 'Add busy time' : 'Add focus time'} onClose={onClose}>
      <form className={styles.dialogForm} onSubmit={submit} noValidate>
        <p className={styles.dialogText}>
          {kind === 'BUSY'
            ? 'Classes, meetings, work shifts: the scheduler won’t plan anything here.'
            : 'When you focus best. The scheduler fills this time first, even outside your working hours.'}
        </p>
        <TextField
          label={kind === 'BUSY' ? 'What is it?' : 'Name'}
          value={title}
          onChange={(e) => setTitle(e.target.value)}
          maxLength={200}
          placeholder={kind === 'BUSY' ? 'Lecture' : undefined}
        />
        <TextField label="Day" type="date" value={date} min={today} onChange={(e) => setDate(e.target.value)} />
        <div className={styles.hours}>
          <TextField label="From" type="time" value={start} onChange={(e) => setStart(e.target.value)} />
          <TextField label="To" type="time" value={end} onChange={(e) => setEnd(e.target.value)} />
        </div>
        {error && <Alert>{error}</Alert>}
        <div className={styles.dialogActions}>
          <Button type="button" variant="ghost" onClick={onClose}>
            Cancel
          </Button>
          <Button type="submit" loading={saving}>
            {kind === 'BUSY' ? 'Add busy time' : 'Add focus time'}
          </Button>
        </div>
      </form>
    </Dialog>
  )
}
