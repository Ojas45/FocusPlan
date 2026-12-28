import type { ReactNode } from 'react'
import { Link } from 'react-router'
import styles from './Faq.module.css'

const QUESTIONS: { q: string; a: ReactNode }[] = [
  { q: 'What does it cost?', a: 'Nothing. Every feature is free, and there’s no card to enter.' },
  {
    q: 'Do I have to install anything?',
    a: 'No. FocusPlan runs in the browser on your computer and your phone, and your plan is the same on both.',
  },
  {
    q: 'Which calendars can I connect?',
    a: 'Google Calendar, Apple Calendar and Outlook. Your meetings come in as busy time, and a private link shows your FocusPlan day in your own calendar app. Some work and school accounts don’t allow this kind of link.',
  },
  {
    q: 'Can the AI change my plan by itself?',
    a: 'No. Tempo suggests, and nothing moves until you press Apply. You can use everything else without ever talking to it.',
  },
  {
    q: 'What happens to what I write here?',
    a: (
      <>
        It’s used to run the app for you, and that’s all: no ads, no trackers, nothing sold. The{' '}
        <Link to="/privacy">privacy policy</Link> lists what’s stored and what the AI service is sent.
      </>
    ),
  },
  {
    q: 'Can I leave and take my data off the servers?',
    a: 'Yes. Delete your account in Settings and your goals, tasks and history are removed from the database straight away.',
  },
]

export function Faq() {
  return (
    <div className={styles.list}>
      {QUESTIONS.map(({ q, a }) => (
        <details key={q} className={styles.item}>
          <summary>{q}</summary>
          <p>{a}</p>
        </details>
      ))}
    </div>
  )
}
