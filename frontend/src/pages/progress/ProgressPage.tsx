import { useCallback, useEffect, useState } from 'react'
import { describeError } from '../../api/errors'
import { progressApi, type FeedItem, type Heatmap, type Progress } from '../../api/progress'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { useDataChanged } from '../../lib/dataEvents'
import { addDays, formatDay, formatMinutes, todayIn } from '../../lib/dates'
import { formatTimeIn, localDateOf } from '../../lib/zonedTime'
import { PageHeader } from '../app/PageHeader'
import { badgeArt } from './badgeArt'
import styles from './ProgressPage.module.css'
import { YearHeatmap } from './YearHeatmap'

export function ProgressPage() {
  const { user } = useAuth()
  const timeZone = user?.timezone ?? 'UTC'
  const [today] = useState(() => todayIn(timeZone))
  const thisYear = Number(today.slice(0, 4))
  const [year, setYear] = useState(thisYear)
  const [progress, setProgress] = useState<Progress | null>(null)
  const [heatmap, setHeatmap] = useState<Heatmap | null>(null)
  const [feed, setFeed] = useState<FeedItem[]>([])
  const [nextBefore, setNextBefore] = useState<number | undefined>()
  const [loadingMore, setLoadingMore] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    Promise.all([progressApi.get(), progressApi.feed()])
      .then(([p, f]) => {
        setProgress(p)
        setFeed(f.items)
        setNextBefore(f.nextBefore)
      })
      .catch((e) => setError(describeError(e).message))
  }, [])

  useEffect(load, [load])
  useDataChanged(load)

  useEffect(() => {
    let cancelled = false
    progressApi
      .heatmap(year)
      .then((h) => !cancelled && setHeatmap(h))
      .catch((e) => !cancelled && setError(describeError(e).message))
    return () => {
      cancelled = true
    }
  }, [year])

  // While another year loads, the old one isn't shown.
  const shownHeatmap = heatmap?.year === year ? heatmap : null

  const loadMore = async () => {
    if (!nextBefore) return
    setLoadingMore(true)
    try {
      const page = await progressApi.feed(nextBefore)
      setFeed((items) => [...items, ...page.items])
      setNextBefore(page.nextBefore)
    } catch (e) {
      setError(describeError(e).message)
    } finally {
      setLoadingMore(false)
    }
  }

  return (
    <div className={styles.page}>
      <PageHeader title="Progress" subtitle="XP, streaks and badges for the work you put in." />
      {error && <Alert>{error}</Alert>}

      {!progress ? (
        <Spinner label="Loading progress" />
      ) : (
        <div className={styles.top}>
          <LevelPanel progress={progress} />
          <StreakPanel progress={progress} />
        </div>
      )}

      <section className={styles.panel} aria-labelledby="heatmap-heading">
        <header className={styles.panelHeader}>
          <div>
            <h2 id="heatmap-heading" className={styles.panelTitle}>
              Focus in {year}
            </h2>
            <p className={styles.panelSub}>
              {shownHeatmap
                ? `${formatMinutes(shownHeatmap.totalMinutes)} over ${shownHeatmap.activeDays} ${shownHeatmap.activeDays === 1 ? 'day' : 'days'}`
                : 'Loading'}
              {shownHeatmap && shownHeatmap.bestDayMinutes > 0 ? `, best day ${formatMinutes(shownHeatmap.bestDayMinutes)}` : ''}
            </p>
          </div>
          <nav className={styles.yearNav} aria-label="Year">
            <Button variant="ghost" onClick={() => setYear(year - 1)}>
              {year - 1}
            </Button>
            <Button variant="ghost" onClick={() => setYear(year + 1)} disabled={year >= thisYear}>
              {year + 1}
            </Button>
          </nav>
        </header>
        {shownHeatmap ? <YearHeatmap data={shownHeatmap} today={today} /> : <Spinner label="Loading the year" />}
      </section>

      <div className={styles.bottom}>
        {progress && <BadgeList progress={progress} timeZone={timeZone} />}

        <section className={styles.panel} aria-labelledby="feed-heading">
          <h2 id="feed-heading" className={styles.panelTitle}>
            Activity
          </h2>
          {progress && feed.length === 0 ? (
            <p className={styles.empty}>Finish a focus session or a task and it will show up here.</p>
          ) : (
            <ol className={styles.feed}>
              {feed.map((item) => (
                <li key={item.id} className={styles.feedItem} data-kind={item.kind}>
                  <span className={styles.feedIcon} aria-hidden="true">
                    {feedIcon(item)}
                  </span>
                  <span className={styles.feedText}>{feedText(item)}</span>
                  <time className={styles.feedTime} dateTime={item.occurredAt}>
                    {when(item.occurredAt, timeZone, today)}
                  </time>
                </li>
              ))}
            </ol>
          )}
          {nextBefore && (
            <Button variant="ghost" onClick={() => void loadMore()} disabled={loadingMore}>
              {loadingMore ? 'Loading' : 'Show older'}
            </Button>
          )}
        </section>
      </div>
    </div>
  )
}

function LevelPanel({ progress }: { progress: Progress }) {
  const span = progress.nextLevelXp - progress.levelStartXp
  const into = progress.xp - progress.levelStartXp
  const percent = Math.round((into / span) * 100)
  return (
    <section className={`${styles.panel} ${styles.level}`} aria-labelledby="level-heading">
      <p className={styles.kicker}>Level</p>
      <h2 id="level-heading" className={styles.levelNumber}>
        {progress.level}
      </h2>
      <div
        className={styles.bar}
        role="progressbar"
        aria-label={`Progress to level ${progress.level + 1}`}
        aria-valuemin={0}
        aria-valuemax={span}
        aria-valuenow={into}
      >
        <span className={styles.barFill} style={{ width: `${percent}%` }} />
      </div>
      <p className={styles.levelNote}>
        <strong>{progress.xp.toLocaleString()} XP</strong>, {(progress.nextLevelXp - progress.xp).toLocaleString()} to
        level {progress.level + 1}
      </p>
      <p className={styles.howTo}>1 XP per focused minute, 10 per task (15 if high priority), 20 for each streak day.</p>
    </section>
  )
}

function StreakPanel({ progress }: { progress: Progress }) {
  const s = progress.streak
  const slots = Array.from({ length: s.maxFreezeTokens }, (_, i) => i < s.freezeTokens)
  let note: string
  if (s.todayCounts) note = 'Today counts. See you tomorrow.'
  else if (s.freezesNeeded > 0)
    note = `You missed ${s.freezesNeeded === 1 ? 'a day' : `${s.freezesNeeded} days`}. Focus ${s.thresholdMinutes} minutes today and ${s.freezesNeeded === 1 ? 'a freeze covers it' : 'freezes cover them'}.`
  else if (s.current > 0) note = `Focus ${s.thresholdMinutes} minutes today to keep it going.`
  else note = `Focus ${s.thresholdMinutes} minutes in a day to start a streak.`
  return (
    <section className={`${styles.panel} ${styles.streak}`} aria-labelledby="streak-heading">
      <p className={styles.kicker}>Streak</p>
      <h2 id="streak-heading" className={styles.streakNumber}>
        {s.current} <span className={styles.unit}>{s.current === 1 ? 'day' : 'days'}</span>
      </h2>
      <p className={styles.streakNote}>{note}</p>
      <div className={styles.freezes}>
        <span className={styles.freezeSlots} aria-hidden="true">
          {slots.map((full, i) => (
            <span key={i} className={styles.freeze} data-full={full}>
              ❄️
            </span>
          ))}
        </span>
        <span>
          {s.freezeTokens} of {s.maxFreezeTokens} streak freezes. You earn one every {s.earnEveryDays} days in a row; a
          freeze covers a missed day on its own.
        </span>
      </div>
      <p className={styles.howTo}>Longest streak: {s.longest} {s.longest === 1 ? 'day' : 'days'}</p>
    </section>
  )
}

function BadgeList({ progress, timeZone }: { progress: Progress; timeZone: string }) {
  const earned = progress.badges.filter((b) => b.earnedAt).length
  return (
    <section className={styles.panel} aria-labelledby="badges-heading">
      <h2 id="badges-heading" className={styles.panelTitle}>
        Badges
      </h2>
      <p className={styles.panelSub}>
        {earned} of {progress.badges.length} earned
      </p>
      <ul className={styles.badges}>
        {progress.badges.map((b) => (
          <li key={b.id} className={styles.badge} data-earned={Boolean(b.earnedAt)}>
            <span className={styles.badgeArt} aria-hidden="true">
              {badgeArt(b.id)}
            </span>
            <span className={styles.badgeText}>
              <span className={styles.badgeTitle}>{b.title}</span>
              <span className={styles.badgeDescription}>
                {b.earnedAt
                  ? `Earned ${formatDay(localDateOf(b.earnedAt, timeZone), { day: 'numeric', month: 'short', year: 'numeric' })}`
                  : b.description}
              </span>
            </span>
            {!b.earnedAt && <span className={styles.srOnly}>Not earned yet</span>}
          </li>
        ))}
      </ul>
    </section>
  )
}

function feedIcon(item: FeedItem): string {
  switch (item.kind) {
    case 'SESSION_COMPLETED':
      return '⏱️'
    case 'TASK_COMPLETED':
      return '✓'
    case 'TASK_MISSED':
      return '↻'
    case 'BADGE_EARNED':
      return badgeArt(item.badgeId)
    case 'LEVEL_UP':
      return '⬆'
  }
}

function feedText(item: FeedItem): string {
  const task = item.taskTitle ? `“${item.taskTitle}”` : 'a deleted task'
  switch (item.kind) {
    case 'SESSION_COMPLETED':
      return item.taskTitle
        ? `Focused ${formatMinutes(item.minutes ?? 0)} on ${task}`
        : `Focused ${formatMinutes(item.minutes ?? 0)}`
    case 'TASK_COMPLETED':
      return `Completed ${task}`
    case 'TASK_MISSED':
      return `${item.taskTitle ? task : 'A task'} wasn’t done${item.date ? ` on ${formatDay(item.date, { weekday: 'short', day: 'numeric', month: 'short' })}` : ''}, so it moved forward`
    case 'BADGE_EARNED':
      return `Earned the ${item.badgeTitle ?? 'new'} badge`
    case 'LEVEL_UP':
      return `Reached level ${item.level}`
  }
}

function when(iso: string, timeZone: string, today: string): string {
  const day = localDateOf(iso, timeZone)
  const time = formatTimeIn(iso, timeZone)
  if (day === today) return time
  if (day === addDays(today, -1)) return `Yesterday ${time}`
  return formatDay(day, { day: 'numeric', month: 'short' })
}
