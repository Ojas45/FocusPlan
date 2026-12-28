import { useEffect, type ReactNode } from 'react'
import { Link } from 'react-router'
import { buttonClass } from '../../components/buttonStyles'
import { TempoMark } from '../../components/TempoMark'
import { PlanDemo } from '../../demos/PlanDemo'
import { RoomDemo } from '../../demos/RoomDemo'
import { TelegramDemo } from '../../demos/TelegramDemo'
import { useReveal } from '../../lib/useReveal'
import { SiteFooter } from '../../site/SiteFooter'
import { SiteHeader } from '../../site/SiteHeader'
import { DayColumn } from './DayColumn'
import { Faq } from './Faq'
import { TempoDemo } from './TempoDemo'
import { TypedHeadline } from './TypedHeadline'
import { WeekChart } from './WeekChart'
import { WeekRibbon } from './WeekRibbon'
import type { BlockKind } from './sampleDay'
import styles from './LandingPage.module.css'

/** A real order: each step needs the one before it. */
const STEPS: { kind: BlockKind; title: string; text: string }[] = [
  {
    kind: 'plan',
    title: 'Write down what you want to do',
    text: 'Add tasks with a rough guess of how long each takes. Have a big goal? Tempo can break it into tasks for you.',
  },
  {
    kind: 'meeting',
    title: 'Press “Plan my week”',
    text: 'FocusPlan fits your tasks around meetings, deadlines and the hours you like to work. You see the plan before it’s saved.',
  },
  {
    kind: 'focus',
    title: 'Start the first block',
    text: 'The timer runs, the session is logged when it ends, and anything you didn’t finish finds a new slot.',
  },
]

/** A section that fades up the first time it scrolls into view. */
function Section({ id, className, labelledBy, children }: { id?: string; className: string; labelledBy: string; children: ReactNode }) {
  const ref = useReveal<HTMLElement>()
  return (
    <section id={id} ref={ref} className={`${className} ${styles.reveal}`} aria-labelledby={labelledBy}>
      {children}
    </section>
  )
}

export function LandingPage() {
  // A link such as /#questions from another page: the section doesn't exist yet when the browser looks for it.
  useEffect(() => {
    const id = window.location.hash.slice(1)
    if (id) document.getElementById(id)?.scrollIntoView()
  }, [])

  return (
    <div className={styles.page}>
      <SiteHeader />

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
            <p className={styles.worksWith}>
              Free to use. Works with Google Calendar, Apple Calendar, Outlook and Telegram.
            </p>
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

        <WeekRibbon />

        <Section id="how" className={styles.how} labelledBy="how-heading">
          <h2 id="how-heading" className={styles.sectionHeading}>
            From a list to a plan in three steps
          </h2>
          <ol className={styles.steps}>
            {STEPS.map((s, i) => (
              <li key={s.title} className={styles.step} style={{ ['--i' as string]: i }}>
                <span className={`${styles.stepNumber} ${styles[s.kind]}`} aria-hidden="true">
                  {i + 1}
                </span>
                <h3>{s.title}</h3>
                <p>{s.text}</p>
              </li>
            ))}
          </ol>
        </Section>

        <Section id="features" className={styles.day} labelledBy="day-heading">
          <div className={styles.dayIntro}>
            <h2 id="day-heading" className={styles.sectionHeading}>
              Your whole day, at a glance
            </h2>
            <p className={styles.sectionText}>
              Every task gets a block with a start and an end. Focus time, meetings and breaks each have their own colour, and
              the yellow line shows where you are right now.
            </p>
          </div>
          <div className={styles.dayColumn} aria-label="An example day in FocusPlan" role="region">
            <DayColumn />
          </div>
        </Section>

        <div className={styles.pair}>
          <Section className={styles.half} labelledBy="rooms-heading">
            <h2 id="rooms-heading" className={styles.halfHeading}>
              Focus alongside other people
            </h2>
            <p className={styles.sectionText}>
              Open a room, share the invite, and work quietly together. Everyone sees who’s in a session and for how long.
              Nobody sees your screen.
            </p>
            <RoomDemo />
          </Section>
          <Section className={styles.half} labelledBy="stats-heading">
            <h2 id="stats-heading" className={styles.halfHeading}>
              See where the hours went
            </h2>
            <p className={styles.sectionText}>
              Planned time next to focused time, day by day, so next week’s plan is more honest than this week’s. Streaks, levels
              and badges keep it going.
            </p>
            <WeekChart />
          </Section>
        </div>

        <Section id="connections" className={styles.split} labelledBy="calendar-heading">
          <div>
            <h2 id="calendar-heading" className={styles.sectionHeading}>
              Plans around the meetings you already have
            </h2>
            <p className={styles.sectionText}>
              Connect Google Calendar, Apple Calendar or Outlook, and meetings show up as busy time. When a new one lands on top
              of your plan, the plan moves out of its way.
            </p>
            <p className={styles.sectionText}>
              It works the other way too: a private link puts your FocusPlan day in the calendar app you already open.
            </p>
          </div>
          <PlanDemo />
        </Section>

        <Section className={`${styles.split} ${styles.flipped}`} labelledBy="telegram-heading">
          <TelegramDemo />
          <div>
            <h2 id="telegram-heading" className={styles.sectionHeading}>
              Start a session from a Telegram chat
            </h2>
            <p className={styles.sectionText}>
              Ask for today’s tasks, start one by its number, and get a message when time’s up. In the evening the bot can check in
              with what you finished and what’s still open.
            </p>
            <p className={styles.sectionText}>
              The timer is the same one everywhere, so the website and the chat always agree.
            </p>
          </div>
        </Section>

        <Section id="questions" className={styles.questions} labelledBy="questions-heading">
          <h2 id="questions-heading" className={styles.sectionHeading}>
            Common questions
          </h2>
          <Faq />
        </Section>

        <Section className={styles.closing} labelledBy="closing-heading">
          <h2 id="closing-heading" className={styles.closingHeading}>
            Plan tomorrow before you close the laptop.
          </h2>
          <Link to="/signup" className={buttonClass('primary', styles.bigButton)}>
            Create your account
          </Link>
        </Section>
      </main>

      <SiteFooter />
    </div>
  )
}
