import { useEffect, useRef, useState } from 'react'
import { TempoMark } from '../../components/TempoMark'
import styles from './TempoDemo.module.css'

type Step =
  | { kind: 'user'; text: string }
  | { kind: 'thinking' }
  | { kind: 'tempo'; text: string; bullets?: string[] }
  | { kind: 'action'; text: string }

/** Two short conversations, played one after the other. Made up for the demo; nothing is sent anywhere. */
const SCENES: Step[][] = [
  [
    { kind: 'user', text: 'Am I taking on too much tomorrow?' },
    { kind: 'thinking' },
    {
      kind: 'tempo',
      text: 'A little. Tomorrow has 6h 30m of tasks against your 5h focus limit, with 4h free between meetings.',
      bullets: ['Move “Write release notes” (1h) to Wednesday', 'Do “Review pull requests” in 45m, not 1h 30m'],
    },
    { kind: 'action', text: 'Move “Write release notes” to Wed' },
  ],
  [
    { kind: 'user', text: 'Add gym tomorrow' },
    { kind: 'thinking' },
    { kind: 'tempo', text: 'Happy to. How long, and morning or evening?' },
    { kind: 'user', text: '1 hour, around 7pm' },
    { kind: 'thinking' },
    { kind: 'tempo', text: 'Your evening is free. Here it is:' },
    { kind: 'action', text: 'Add “Gym”, Tue 19:00–20:00' },
  ],
]

const TYPE_MS = 38
const THINK_MS = 1100
const READ_MS = 1500
const APPLY_DELAY_MS = 1300
const SCENE_PAUSE_MS = 2600

function prefersStill() {
  return typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

/**
 * A looping, animated example of a conversation with Tempo for the landing page. The question types itself, Tempo
 * "thinks", answers, and its suggestion gets applied. It plays only while on screen, so it starts from the beginning
 * when you scroll to it. With reduced motion it shows the first conversation, finished.
 */
export function TempoDemo() {
  const still = prefersStill()
  const [scene, setScene] = useState(0)
  // How many steps of the scene are on screen, and how much of the last user message has been typed.
  const [shown, setShown] = useState(still ? SCENES[0].length : 0)
  const [typed, setTyped] = useState(0)
  const [applied, setApplied] = useState(still)
  const ref = useRef<HTMLDivElement>(null)
  const [inView, setInView] = useState(typeof IntersectionObserver === 'undefined')

  useEffect(() => {
    const el = ref.current
    if (!el || typeof IntersectionObserver === 'undefined') return
    const observer = new IntersectionObserver(([entry]) => setInView(entry.isIntersecting), { threshold: 0.4 })
    observer.observe(el)
    return () => observer.disconnect()
  }, [])

  useEffect(() => {
    if (still || !inView) return
    const steps = SCENES[scene]
    let timer: number

    if (shown < steps.length) {
      const next = steps[shown]
      const current = shown > 0 ? steps[shown - 1] : null
      if (current?.kind === 'user' && typed < current.text.length) {
        timer = window.setTimeout(() => setTyped((t) => t + 1), TYPE_MS)
      } else if (current?.kind === 'thinking') {
        // The dots give way to the answer.
        timer = window.setTimeout(() => setShown((s) => s + 1), THINK_MS)
      } else {
        const wait = shown === 0 ? 500 : current?.kind === 'tempo' ? READ_MS : 350
        timer = window.setTimeout(() => {
          if (next.kind === 'user') setTyped(0)
          setShown((s) => s + 1)
        }, wait)
      }
    } else if (!applied) {
      timer = window.setTimeout(() => setApplied(true), APPLY_DELAY_MS)
    } else {
      timer = window.setTimeout(() => {
        setScene((s) => (s + 1) % SCENES.length)
        setShown(0)
        setTyped(0)
        setApplied(false)
      }, SCENE_PAUSE_MS)
    }
    return () => window.clearTimeout(timer)
  }, [still, inView, scene, shown, typed, applied])

  const steps = SCENES[scene].slice(0, shown)
  // A "thinking" step shows only while it is the newest one.
  const visible = steps.filter((s, i) => s.kind !== 'thinking' || i === steps.length - 1)

  return (
    <div ref={ref} className={styles.window} role="img" aria-label="An example conversation with Tempo, the AI assistant">
      <div className={styles.bar} aria-hidden="true">
        <TempoMark size="sm" />
        <span className={styles.barName}>Tempo</span>
        <span className={styles.barNote}>Example</span>
      </div>
      <div className={styles.messages} aria-hidden="true" key={scene}>
        {visible.map((step, i) => {
          const last = i === visible.length - 1
          switch (step.kind) {
            case 'user': {
              const text = last && !still ? step.text.slice(0, typed) : step.text
              return (
                <p key={i} className={styles.user}>
                  {text}
                  {last && !still && typed < step.text.length && <span className={styles.caret} />}
                </p>
              )
            }
            case 'thinking':
              return (
                <div key={i} className={styles.tempoRow}>
                  <TempoMark size="sm" />
                  <span className={styles.dots}>
                    <span />
                    <span />
                    <span />
                  </span>
                </div>
              )
            case 'tempo':
              return (
                <div key={i} className={styles.tempoRow}>
                  <TempoMark size="sm" />
                  <div className={styles.tempo}>
                    <p>{step.text}</p>
                    {step.bullets && (
                      <ul>
                        {step.bullets.map((b) => (
                          <li key={b}>{b}</li>
                        ))}
                      </ul>
                    )}
                  </div>
                </div>
              )
            case 'action':
              return (
                <div key={i} className={styles.action} data-applied={applied}>
                  <span className={styles.actionText}>{step.text}</span>
                  <span className={styles.apply}>{applied ? 'Applied ✓' : 'Apply'}</span>
                </div>
              )
          }
        })}
      </div>
    </div>
  )
}
