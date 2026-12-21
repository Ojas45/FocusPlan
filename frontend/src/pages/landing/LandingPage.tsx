import { Link } from 'react-router'
import { buttonClass } from '../../components/buttonStyles'
import { Logo } from '../../components/Logo'
import { TempoMark } from '../../components/TempoMark'
import { ThemeToggle } from '../../components/ThemeToggle'
import { useReveal } from '../../lib/useReveal'
import { DayColumn } from './DayColumn'
import { TempoDemo } from './TempoDemo'
import { TypedHeadline } from './TypedHeadline'
import type { BlockKind } from './sampleDay'
import styles from './LandingPage.module.css'

const YEAR = new Date().getFullYear()


const FEATURES: { kind: BlockKind; title: string; text: string }[] = [
  {
    kind: 'plan',
    title: 'Plan the day in blocks',
    text: 'Put each task on your day with a start and an end. Today shows what’s next; Planner lays out the whole week.',
  },
  {
    kind: 'focus',
    title: 'Work one block at a time',
    text: 'Start a block and FocusPlan runs the timer, keeps the rest of your list out of sight, and logs the session when it ends.',
  },
  {
    kind: 'meeting',
    title: 'Focus alongside other people',
    text: 'Join a room to work quietly with friends or teammates. Everyone sees who’s in a session; nobody sees your screen.',
  },
  {
    kind: 'break',
    title: 'See where the hours went',
    text: 'Planned time next to focused time, day by day, so next week’s plan is more honest than this week’s.',
  },
]

export function LandingPage() {
  const featuresRef = useReveal<HTMLElement>()
  const dayRef = useReveal<HTMLElement>()
  const closingRef = useReveal<HTMLElement>()
  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <Logo />
        <nav className={styles.headerNav} aria-label="Account">
          <ThemeToggle compact />
          <Link to="/login" className={styles.loginLink}>
            Log in
          </Link>
          <Link to="/signup" className={buttonClass('primary')}>
            Create account
          </Link>
        </nav>
      </header>

      <main>
        <section className={styles.hero}>
          <div className={styles.heroText}>
            <TypedHeadline text="Level up your day." className={styles.headline} />
            <p className={styles.lede}>
              FocusPlan turns your task list into a timed plan for the day, runs a focus timer for each block, and
              shows you where the time really went. Tempo, the built-in AI assistant, helps you plan it.
            </p>
            <div className={styles.actions}>
              <Link to="/signup" className={buttonClass('primary', styles.bigButton)}>
                Create your account
              </Link>
              <Link to="/login" className={styles.secondaryLink}>
                I already have one
              </Link>
            </div>
          </div>
          <section className={styles.heroDemo} aria-labelledby="tempo-heading">
            <div className={styles.tempoHeader}>
              <TempoMark />
              <h2 id="tempo-heading" className={styles.tempoHeading}>
                Meet Tempo, your AI planning assistant
              </h2>
            </div>
            <p className={styles.tempoText}>
              Tempo knows your tasks, deadlines and calendar. Ask what to do next, talk a goal through, or ask for a
              change. Nothing in your plan moves until you press Apply.
            </p>
            <TempoDemo />
            <p className={styles.tempoNote}>
              Tempo sends your messages and a summary of your plan to an AI service to answer.{' '}
              <Link to="/privacy">What’s sent</Link>
            </p>
          </section>
        </section>

        <section ref={featuresRef} className={`${styles.features} ${styles.reveal}`}>
          <h2 className={styles.featuresHeading}>Plan it, do it, look back.</h2>
          <ul className={styles.featureList}>
            {FEATURES.map((f, i) => (
              <li key={f.title} className={styles.feature} style={{ ['--i' as string]: i }}>
                <span className={`${styles.swatch} ${styles[f.kind]}`} aria-hidden="true" />
                <h3 className={styles.featureTitle}>{f.title}</h3>
                <p className={styles.featureText}>{f.text}</p>
              </li>
            ))}
          </ul>
        </section>

        <section ref={dayRef} className={`${styles.day} ${styles.reveal}`} aria-labelledby="day-heading">
          <div className={styles.dayIntro}>
            <h2 id="day-heading" className={styles.dayHeading}>
              Your whole day, at a glance.
            </h2>
            <p className={styles.dayText}>
              Every task gets a block with a start and an end. Focus time, meetings and breaks each have their own
              colour, and the yellow line shows where you are right now.
            </p>
          </div>
          <div className={styles.dayColumn} aria-label="An example day in FocusPlan" role="region">
            <DayColumn />
          </div>
        </section>

        <section ref={closingRef} className={`${styles.closing} ${styles.reveal}`}>
          <h2 className={styles.closingHeading}>Plan tomorrow before you close the laptop.</h2>
          <Link to="/signup" className={buttonClass('primary', styles.bigButton)}>
            Create your account
          </Link>
        </section>
      </main>

      <footer className={styles.footer}>
        <Logo />
        <div className={styles.footerMeta}>
          <Link to="/privacy">Privacy</Link>
          <span>© {YEAR} FocusPlan</span>
        </div>
      </footer>
    </div>
  )
}
