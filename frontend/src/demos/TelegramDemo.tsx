import { useSequence } from './useSequence'
import styles from './TelegramDemo.module.css'

/** Made up, but worded the way the bot really answers (see Messages and TelegramCommands in the backend). */
const MESSAGES: { from: 'you' | 'bot'; text: string; at: string }[] = [
  { from: 'you', text: '/today', at: '09:58' },
  { from: 'bot', text: 'To do today:\n1. Draft the proposal (1h 30m)\n2. Call the bank (15m)\n\nFocused today: 45m', at: '09:58' },
  { from: 'you', text: '/start 1 25', at: '10:00' },
  { from: 'bot', text: 'Started: Draft the proposal, 25m.\nI’ll tell you when time’s up.', at: '10:00' },
  { from: 'bot', text: 'Time’s up: 25m on Draft the proposal.\nSend /stop to finish, or keep going.', at: '10:25' },
]
const DELAYS = [600, 900, 1900, 800, 1900] as const

/** An example chat with the Telegram bot, one message at a time. */
export function TelegramDemo() {
  const { ref, step } = useSequence<HTMLDivElement>(DELAYS)
  const waiting = step < MESSAGES.length && MESSAGES[step].from === 'bot' && step > 0
  return (
    <div ref={ref} className={styles.chat} role="img" aria-label="An example chat with the FocusPlan bot on Telegram">
      <div className={styles.bar} aria-hidden="true">
        <span className={styles.name}>FocusPlan bot</span>
        <span className={styles.note}>Example</span>
      </div>
      <div className={styles.messages} aria-hidden="true">
        {MESSAGES.slice(0, step).map((m, i) => (
          <p key={i} className={styles.message} data-from={m.from}>
            {m.text}
            <time>{m.at}</time>
          </p>
        ))}
        {waiting && (
          <p className={styles.message} data-from="bot">
            <span className={styles.dots}>
              <span />
              <span />
              <span />
            </span>
          </p>
        )}
      </div>
    </div>
  )
}
