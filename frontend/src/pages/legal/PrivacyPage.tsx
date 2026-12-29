import { Link } from 'react-router'
import { useAuth } from '../../auth/authContext'
import { Logo } from '../../components/Logo'
import { SiteFooter } from '../../site/SiteFooter'
import styles from './PrivacyPage.module.css'

const UPDATED = '29 December 2026'
/** Optional contact address for privacy questions, set at build time. */
const CONTACT = import.meta.env.VITE_CONTACT_EMAIL

/** Plain-language privacy policy. Keep it true to what the code does: update it with any change in data use. */
export function PrivacyPage() {
  const { status } = useAuth()
  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <Link to="/" aria-label="FocusPlan home">
          <Logo />
        </Link>
        <Link to={status === 'authenticated' ? '/today' : '/'}>{status === 'authenticated' ? 'Back to the app' : 'Home'}</Link>
      </header>

      <main className={styles.content}>
        <h1>Privacy policy</h1>
        <p className={styles.updated}>
          Last updated <time dateTime="2026-12-29">{UPDATED}</time>
        </p>

        <p>
          FocusPlan is a small personal planning app. This page explains what it stores about you, why, and how to
          remove it. The short version: only what the app needs to work, nothing sold, no ads, no trackers.
        </p>

        <h2>What we store</h2>
        <ul>
          <li>
            <strong>Your account:</strong> your email address and your time zone. Sign-up, email confirmation, password
            resets and “Continue with Google” are handled by Firebase, a Google service: it keeps your email address and,
            if you chose a password, a scrambled form of it, and it sees your IP address when you sign in. If you use
            Google, Firebase also receives your name and profile picture from Google; FocusPlan itself keeps only your
            email address and the id Firebase gave you. Accounts made before we used Firebase have a one-way hash of the
            password (bcrypt) with us instead, so no one can read it back, including us.
          </li>
          <li>
            <strong>What you create:</strong> goals, tasks (with their priority and deadline), time blocks (including
            busy and preferred times), focus sessions with their times, your planner settings, the weekly reviews
            written for you, and your chats with the assistant (you can delete any chat in the assistant panel).
            From these the app also keeps your progress: focus minutes and task counts per day (for the yearly
            heatmap), the XP each session, task and streak day earned you, your level, streak, streak freezes and
            badges, and an activity feed of what you finished, missed or unlocked. Behind the scenes, each of these
            steps is passed between parts of the app as a short event holding ids, minutes and dates, never task
            names or notes; those events are deleted within about a week.
          </li>
          <li>
            <strong>AI features, only when you use them:</strong> when you ask for a goal to be broken down, the goal,
            its deadline and any notes you add are sent to the AI service FocusPlan uses to suggest tasks (the app names
            it next to the button that sends it, for example Groq or xAI); nothing is saved
            until you confirm the tasks. A weekly review sends that week’s totals: focus minutes per day and per goal
            (with goal names), task counts, your streak and how your estimates compare with the time you spent; task
            names are not sent for reviews. Sunday reviews are off unless you turn them on. When you message Tempo,
            the assistant, your message, the recent messages of that chat, and a summary of your planner are sent: goal
            names, tasks from two weeks ago to four weeks ahead (names, days, estimates, priorities, deadlines), your
            calendar for the next week, your settings and your focus totals. Task notes and your email are never
            sent. The assistant only suggests changes; nothing changes until you press Apply. That service
            processes what it is sent to answer the request, under its own privacy terms. FocusPlan currently uses a
            free plan, and some providers (Google’s Gemini free tier, for example) may use what they are sent to
            improve their products, so don’t put anything in a goal, task name or message that you wouldn’t want
            shared that way. To keep the AI fair to share,
            we count your AI requests and assistant messages per day.
          </li>
          <li>
            <strong>Talking to Tempo, only if you use the microphone:</strong> your browser turns what you say into text, not
            FocusPlan. Some browsers do that online: Chrome, for example, usually sends the audio to Google. We never receive
            or keep a recording; the text is handled like a message you typed. Tempo’s replies are read by a voice on
            your device when there is one. If there isn’t, or if you pick an online voice in Settings, the reply’s text is sent
            to the voice’s maker to be read.
          </li>
          <li>
            <strong>Rooms you join:</strong> the other members of a room see a name made from the part of your email
            before the @ (never the full address), whether you have the room open, and, while you focus, the title of
            the task you’re on and how long is left. They also see your total focus minutes for the week on the room’s
            leaderboard. Leave a room and none of this is shown to its members any more.
          </li>
          <li>
            <strong>Calendars, only if you connect them:</strong> when you add a calendar we store its private link and read
            it about every half hour. We keep its name and the titles and times of your meetings for the next 60 days, and
            nothing else about them (no guests, notes or places). If you message Tempo, the times of those meetings are sent
            to the AI service, never their titles. Remove the calendar in Connections and its link and meetings are deleted. If
            you create a private link to your plan, whoever has it, including the calendar service you give it to, can see
            your planned blocks and task names. We keep only a hash of that link, and turning it off stops it working.
          </li>
          <li>
            <strong>Telegram, only if you connect it:</strong> we store your chat’s id, your check-in time and whether
            check-ins are on. What the bot sends you (task names, focus times, your streak and part of your email
            address) and what you write to it pass through Telegram, under its own privacy terms. We don’t keep your
            messages; a name you start with /start becomes a task like any other. Disconnect in Connections or with /unlink
            and we forget the chat.
          </li>
          <li>
            <strong>Feedback you send:</strong> your message, whether it’s an idea or a problem, when you sent it and which
            part of the app you were in. The person who runs FocusPlan reads it with your email address, to be able to
            answer. It’s deleted with your account.
          </li>
          <li>
            <strong>Sign-in tokens:</strong> to keep you logged in, your browser keeps two tokens in its local storage.
            We keep only a hash of the long-lived one, so we can end sessions when you log out.
          </li>
          <li>
            <strong>Technical logs:</strong> like any website, our hosting providers record requests, including IP
            addresses, to run and protect the service. To slow down password guessing, the app also counts recent
            sign-in attempts per IP address and email. Those counts are kept in memory only and cleared within a day. We
            also measure how the service runs (how many requests, how fast, how many errors) as totals that say nothing
            about any one person.
          </li>
        </ul>

        <h2>What we don’t do</h2>
        <ul>
          <li>No advertising, no analytics or tracking scripts, and no cookies of our own. Google may set its own in its sign-in
            window.</li>
          <li>We don’t sell or share your data, and we don’t use it for anything other than running FocusPlan.</li>
        </ul>

        <h2>Where it lives</h2>
        <p>
          The website is served by Vercel. The app’s server runs on Render and the database on Neon, both in Singapore.
          Live room status (who is online or focusing, the shared timer, weekly totals) is held briefly in a cache on
          Render, also in Singapore; it expires on its own and is rebuilt from the database when needed, and so is
          the counts of your AI requests and assistant messages for the day. AI requests are processed by the AI service, outside Singapore (usually in the United States).
          Sign-in details kept by Firebase are processed by Google, usually in the United States.
          All traffic between your browser, the server and the database is encrypted (HTTPS/TLS).
        </p>

        <h2>How long we keep it</h2>
        <p>
          As long as you have an account. When you delete it, your account and everything in it are removed from the
          database immediately, and your sign-in is removed from Firebase. Our database provider keeps short-lived recovery copies, which expire within days.
        </p>

        <h2>Your choices</h2>
        <ul>
          <li>You can see and edit what you’ve created in the app itself. Feedback can’t be changed once it’s sent.</li>
          <li>
            You can delete your account at any time in{' '}
            {status === 'authenticated' ? <Link to="/settings">Settings</Link> : 'Settings'}. It takes effect straight
            away.
          </li>
          {CONTACT && (
            <li>
              For anything else, like a copy of your data or a question about this policy, email{' '}
              <a href={`mailto:${CONTACT}`}>{CONTACT}</a>.
            </li>
          )}
        </ul>

        <h2>Changes</h2>
        <p>If this policy changes, this page will be updated and the date at the top will change.</p>
      </main>
      <SiteFooter />
    </div>
  )
}
