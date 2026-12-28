import { useEffect, useState } from 'react'
import { describeError } from '../../api/errors'
import { telegramApi, type TelegramStatus } from '../../api/telegram'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { buttonClass } from '../../components/buttonStyles'
import { SelectField } from '../../components/Field'
import styles from './ConnectionsPage.module.css'

const CHECK_MS = 3000
/** Every half hour from 17:00 to 23:00. */
const TIMES = Array.from({ length: 13 }, (_, i) => `${17 + Math.floor(i / 2)}:${i % 2 ? '30' : '00'}`)

/** Connects a Telegram chat and sets its evening check-in. */
export function TelegramConnection() {
  const [status, setStatus] = useState<TelegramStatus | null>(null)
  const [linkUrl, setLinkUrl] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  useEffect(() => {
    let cancelled = false
    telegramApi.status().then(
      (loaded) => !cancelled && setStatus(loaded),
      () => {
        if (!cancelled) setStatus({ available: false, linked: false })
      },
    )
    return () => {
      cancelled = true
    }
  }, [])

  // The other half of linking happens in Telegram, so look until it's done.
  useEffect(() => {
    if (!linkUrl) return
    let cancelled = false
    const id = window.setInterval(() => {
      if (document.visibilityState !== 'visible') return
      telegramApi.status().then(
        (loaded) => {
          if (cancelled || !loaded.linked) return
          setStatus(loaded)
          setLinkUrl(null)
        },
        () => {
          // The next look may work.
        },
      )
    }, CHECK_MS)
    return () => {
      cancelled = true
      window.clearInterval(id)
    }
  }, [linkUrl])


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

  const { linked = false, available = false, reminders = true, reminderTime = '21:00' } = status ?? {}
  const times = TIMES.includes(reminderTime) ? TIMES : [reminderTime, ...TIMES]
  const save = (on: boolean, time: string) =>
    void run(async () => setStatus(await telegramApi.saveSettings(on, time)))

  return (
    <section id="telegram" className={styles.section} aria-labelledby="telegram-heading">
      <h2 id="telegram-heading" className={styles.heading}>
        Telegram
      </h2>
      {error && <Alert>{error}</Alert>}
      {!status ? null : !available && !linked ? (
        <p className={styles.text}>
          Start focus sessions, see today’s tasks and get an evening check-in, all from a chat. The bot isn’t available right
          now, so check back later.
        </p>
      ) : linked ? (
        <>
          <p className={styles.text}>
            Connected{status?.botUsername ? ` to @${status.botUsername}` : ''}. Send it /today, /start or /stop.
          </p>
          <label className={styles.toggle}>
            <input
              type="checkbox"
              checked={reminders}
              disabled={busy}
              onChange={(e) => save(e.target.checked, reminderTime)}
            />
            Check in with me every evening
          </label>
          <SelectField
            label="Check-in time"
            value={reminderTime}
            disabled={busy || !reminders}
            onChange={(e) => save(reminders, e.target.value)}
          >
            {times.map((time) => (
              <option key={time}>{time}</option>
            ))}
          </SelectField>
          <div>
            <Button
              variant="ghost"
              disabled={busy}
              onClick={() =>
                void run(async () => {
                  await telegramApi.unlink()
                  setStatus({ available, linked: false, botUsername: status?.botUsername })
                })
              }
            >
              Disconnect Telegram
            </Button>
          </div>
        </>
      ) : linkUrl ? (
        <>
          <p className={styles.text}>
            Open the bot and press Start. This page updates once you’re connected. The link works once, for 10 minutes, so
            don’t share it.
          </p>
          <div>
            <a className={buttonClass()} href={linkUrl} target="_blank" rel="noreferrer">
              Open Telegram
            </a>
          </div>
        </>
      ) : (
        <>
          <p className={styles.text}>
            Start and stop focus sessions from a chat, see today’s tasks, and get a check-in every evening. Your task names
            and focus times are sent through Telegram when you use it.
          </p>
          <div>
            <Button
              variant="ghost"
              loading={busy}
              onClick={() => void run(async () => setLinkUrl((await telegramApi.createLink()).url))}
            >
              Connect Telegram
            </Button>
          </div>
        </>
      )}
    </section>
  )
}
