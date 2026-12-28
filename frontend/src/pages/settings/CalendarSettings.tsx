import { useEffect, useRef, useState, type FormEvent } from 'react'
import { useLocation } from 'react-router'
import { calendarsApi, type Calendars, type ImportedCalendar } from '../../api/calendars'
import { describeError } from '../../api/errors'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { buttonClass } from '../../components/buttonStyles'
import { TextField } from '../../components/Field'
import styles from './SettingsPage.module.css'

/** Meetings in, plan out: imports outside calendars and gives out the private link to the user's own. */
export function CalendarSettings() {
  const [calendars, setCalendars] = useState<Calendars | null>(null)
  const [error, setError] = useState<string | null>(null)
  const { hash } = useLocation()
  const section = useRef<HTMLElement>(null)
  const loaded = calendars !== null

  // The router doesn't follow "#calendars" itself, and the section only has its height once it has loaded.
  useEffect(() => {
    if (loaded && hash === '#calendars') section.current?.scrollIntoView()
  }, [loaded, hash])

  useEffect(() => {
    let cancelled = false
    calendarsApi.get().then(
      (found) => !cancelled && setCalendars(found),
      (e: unknown) => !cancelled && setError(describeError(e).message),
    )
    return () => {
      cancelled = true
    }
  }, [])

  return (
    <section id="calendars" ref={section} className={`${styles.section} ${styles.linked}`} aria-labelledby="calendars-heading">
      <h2 id="calendars-heading" className={styles.heading}>
        Calendars
      </h2>
      {error && <Alert>{error}</Alert>}
      {calendars && (
        <>
          <Imports
            imports={calendars.imports}
            onChange={(change) => setCalendars((c) => c && { ...c, imports: change(c.imports) })}
          />
          <Feed on={calendars.feedOn} onChange={(feedOn) => setCalendars((c) => c && { ...c, feedOn })} />
        </>
      )}
    </section>
  )
}

function Imports({
  imports,
  onChange,
}: {
  imports: ImportedCalendar[]
  onChange: (change: (list: ImportedCalendar[]) => ImportedCalendar[]) => void
}) {
  const { user } = useAuth()
  const [url, setUrl] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState<string | null>(null)

  async function run(what: string, action: () => Promise<void>) {
    setError(null)
    setBusy(what)
    try {
      await action()
    } catch (err) {
      setError(describeError(err).message)
    } finally {
      setBusy(null)
    }
  }

  function add(e: FormEvent) {
    e.preventDefault()
    if (!url.trim()) {
      setError('Paste your calendar’s private link first.')
      return
    }
    void run('add', async () => {
      const added = await calendarsApi.add(url.trim())
      onChange((list) => [...list, added])
      setUrl('')
    })
  }

  const when = (iso: string) =>
    new Intl.DateTimeFormat(undefined, {
      day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit', timeZone: user?.timezone,
    }).format(new Date(iso))

  return (
    <div className={styles.part}>
      <h3 className={styles.subheading}>Bring your meetings in</h3>
      <p className={styles.text}>
        Meetings from Google Calendar, Apple Calendar or Outlook show up as busy time, and the scheduler plans around them.
        They’re checked about every half hour while FocusPlan is in use.
      </p>
      {imports.length > 0 && (
        <ul className={styles.calendars}>
          {imports.map((c) => (
            <li key={c.id}>
              <div className={styles.calendarInfo}>
                <strong>{c.name}</strong>
                <span className={styles.text}>
                  {c.upcoming === 1 ? '1 meeting' : `${c.upcoming} meetings`} coming up
                  {c.lastSyncedAt && `, updated ${when(c.lastSyncedAt)}`}
                </span>
                {c.lastError && <Alert>{c.lastError}</Alert>}
              </div>
              <Button
                variant="ghost"
                disabled={busy !== null}
                loading={busy === c.id}
                aria-label={`Update ${c.name} now`}
                onClick={() =>
                  void run(c.id, async () => {
                    const synced = await calendarsApi.sync(c.id)
                    onChange((list) => list.map((x) => (x.id === c.id ? synced : x)))
                  })
                }
              >
                Update now
              </Button>
              <Button
                variant="ghost"
                disabled={busy !== null}
                aria-label={`Remove ${c.name}`}
                onClick={() =>
                  void run('remove', async () => {
                    await calendarsApi.remove(c.id)
                    onChange((list) => list.filter((x) => x.id !== c.id))
                  })
                }
              >
                Remove
              </Button>
            </li>
          ))}
        </ul>
      )}
      <form className={styles.form} onSubmit={add} noValidate>
        <TextField
          label="Private calendar link"
          type="url"
          autoComplete="off"
          value={url}
          onChange={(e) => setUrl(e.target.value)}
          maxLength={2000}
          hint="Anyone with this link can read that calendar. We store it only to read your meetings and never show it again."
        />
        {error && <Alert>{error}</Alert>}
        <div>
          <Button type="submit" variant="ghost" loading={busy === 'add'} disabled={busy !== null && busy !== 'add'}>
            Add calendar
          </Button>
        </div>
      </form>
      <details className={styles.help}>
        <summary>Where do I find the link?</summary>
        <ul>
          <li>
            <strong>Google Calendar, on a computer:</strong> Settings, pick your calendar on the left, then copy “Secret
            address in iCal format”. Work and school accounts may hide it.
          </li>
          <li>
            <strong>Outlook on the web:</strong> Settings, Calendar, Shared calendars, publish a calendar, then copy the ICS
            link.
          </li>
          <li>
            <strong>Apple Calendar:</strong> share an iCloud calendar as a public calendar and copy its link.
          </li>
        </ul>
      </details>
    </div>
  )
}

function Feed({ on, onChange }: { on: boolean; onChange: (on: boolean) => void }) {
  const [link, setLink] = useState<string | null>(null)
  const [copied, setCopied] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function run(action: () => Promise<void>) {
    setError(null)
    setBusy(true)
    try {
      await action()
    } catch (err) {
      setError(describeError(err).message)
    } finally {
      setBusy(false)
    }
  }

  const create = () =>
    void run(async () => {
      setLink(await calendarsApi.createFeed())
      setCopied(false)
      onChange(true)
    })

  async function copy() {
    try {
      await navigator.clipboard.writeText(link!)
      setCopied(true)
    } catch {
      setError('Couldn’t copy it. Select the link and copy it yourself.')
    }
  }

  return (
    <div className={styles.part}>
      <h3 className={styles.subheading}>See your plan in your calendar</h3>
      <p className={styles.text}>
        A private link that shows your planned blocks and tasks in Google Calendar, Apple Calendar or Outlook. Your calendar
        decides how often it checks for changes; that can take several hours.
      </p>
      {error && <Alert>{error}</Alert>}
      {link && (
        <>
          <TextField
            label="Your private link"
            value={link}
            readOnly
            onFocus={(e) => e.target.select()}
            hint="Copy it now: it’s shown only once. Anyone who has it can see your plan."
          />
          <div className={styles.buttons}>
            <Button onClick={() => void copy()}>{copied ? 'Copied' : 'Copy link'}</Button>
            <a className={buttonClass('ghost')} href={link.replace(/^https?:/, 'webcal:')}>
              Open in Apple Calendar
            </a>
          </div>
          <p className={styles.text}>
            In Google Calendar on a computer, choose “Other calendars”, then “From URL”, and paste it. In Outlook, choose
            “Add calendar”, then “Subscribe from web”.
          </p>
        </>
      )}
      {on && !link && (
        <p className={styles.text}>Your link is on. If you’ve lost it, make a new one; the old one stops working.</p>
      )}
      <div className={styles.buttons}>
        {!link && (
          <Button variant="ghost" loading={busy} onClick={create}>
            {on ? 'Make a new link' : 'Create private link'}
          </Button>
        )}
        {on && (
          <Button
            variant="ghost"
            disabled={busy}
            onClick={() =>
              void run(async () => {
                await calendarsApi.turnOffFeed()
                setLink(null)
                onChange(false)
              })
            }
          >
            Turn off link
          </Button>
        )}
      </div>
    </div>
  )
}
