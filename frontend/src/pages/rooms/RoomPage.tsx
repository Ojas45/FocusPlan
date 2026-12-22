import { useState, type FormEvent } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { describeError } from '../../api/errors'
import { formatInviteCode, roomsApi, type RoomTimer } from '../../api/rooms'
import { useAuth } from '../../auth/authContext'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { Dialog } from '../../components/Dialog'
import { TextField } from '../../components/Field'
import { FullPageSpinner } from '../../components/Spinner'
import { formatClock, formatDay, formatMinutes } from '../../lib/dates'
import { secondsLeft, useNow, useRoom, type LiveMember, type Synced } from '../../rooms/useRoom'
import { useRoomTimerSounds } from '../../rooms/useRoomTimerSounds'
import styles from './RoomPage.module.css'

export function RoomPage() {
  const { roomId = '' } = useParams()
  const { user } = useAuth()
  const navigate = useNavigate()
  const room = useRoom(roomId)
  const now = useNow()
  useRoomTimerSounds(room.room ? room.timer : undefined, user?.id ?? '')
  const [leaving, setLeaving] = useState(false)

  if (room.gone) {
    return (
      <div className={styles.page}>
        <Alert>This room doesn’t exist any more, or you’re no longer in it.</Alert>
        <p>
          <Link to="/rooms">Back to your rooms</Link>
        </p>
      </div>
    )
  }
  if (!room.room) return <FullPageSpinner />

  const me = user?.id ?? ''
  const isOwner = room.room.ownerId === me
  const owner = room.members.find((m) => m.owner)

  return (
    <div className={styles.page}>
      <header className={styles.header}>
        <div>
          <p className={styles.back}>
            <Link to="/rooms">Rooms</Link>
          </p>
          <h1 className={styles.title}>{room.room.name}</h1>
        </div>
        <div className={styles.headerActions}>
          <InviteCode code={room.room.inviteCode} />
          <Button variant="ghost" onClick={() => setLeaving(true)}>
            Leave
          </Button>
        </div>
      </header>

      {room.connection !== 'live' && (
        <p className={styles.connection} role="status">
          {room.connection === 'connecting' ? 'Connecting to live updates…' : 'Live updates paused. Reconnecting…'}
        </p>
      )}

      <TimerPanel
        roomId={roomId}
        timer={room.timer}
        now={now}
        me={me}
        isOwner={isOwner}
        ownerName={owner?.name}
        onTimer={room.setTimer}
      />

      <div className={styles.columns}>
        <MembersPanel
          // You're here while your own connection is up, whatever an earlier snapshot said.
          members={
            room.connection === 'live'
              ? room.members.map((m) => (m.userId === me ? { ...m, online: true } : m))
              : room.members
          }
          me={me}
          now={now}
        />
        {room.leaderboard && <LeaderboardPanel leaderboard={room.leaderboard} me={me} />}
      </div>

      {leaving && (
        <LeaveDialog
          name={room.room.name}
          isOwner={isOwner}
          next={room.members.find((m) => m.userId !== me)?.name}
          onClose={() => setLeaving(false)}
          onLeave={async () => {
            await roomsApi.leave(roomId)
            navigate('/rooms', { replace: true })
          }}
        />
      )}
    </div>
  )
}

function InviteCode({ code }: { code: string }) {
  const [copied, setCopied] = useState(false)
  const link = `${location.origin}/rooms/join/${code}`
  async function copy() {
    try {
      await navigator.clipboard.writeText(link)
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    } catch {
      // Clipboard blocked: the code is on screen to copy by hand.
    }
  }
  return (
    <div className={styles.invite}>
      <span className={styles.inviteLabel}>Invite code</span>
      <span className={styles.inviteCode}>{formatInviteCode(code)}</span>
      <Button variant="ghost" onClick={() => void copy()} aria-live="polite">
        {copied ? 'Link copied' : 'Copy invite link'}
      </Button>
    </div>
  )
}

// ---- Group timer -------------------------------------------------------------------------------

type TimerProps = {
  roomId: string
  timer: Synced<RoomTimer> | null
  now: number
  me: string
  isOwner: boolean
  ownerName?: string
  onTimer: (timer: RoomTimer | null) => void
}

function TimerPanel({ roomId, timer, now, me, isOwner, ownerName, onTimer }: TimerProps) {
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function run(action: () => Promise<RoomTimer | null>) {
    setBusy(true)
    setError(null)
    try {
      onTimer(await action())
    } catch (err) {
      setError(describeError(err).message)
    } finally {
      setBusy(false)
    }
  }

  if (!timer) {
    return (
      <section className={styles.timer} aria-labelledby="timer-heading">
        <h2 id="timer-heading" className={styles.panelTitle}>
          Group timer
        </h2>
        {error && <Alert>{error}</Alert>}
        {isOwner ? (
          <StartTimerForm busy={busy} onStart={(settings) => run(() => roomsApi.startTimer(roomId, settings))} />
        ) : (
          <p className={styles.muted}>
            No timer running. {ownerName ? `${ownerName} (the owner)` : 'The owner'} can start one for everyone.
          </p>
        )}
      </section>
    )
  }

  // A paused timer shows the time left when it was paused, without counting down.
  const left = timer.paused ? timer.remainingSeconds : secondsLeft(timer, now)
  const focus = timer.phase === 'FOCUS'
  const joined = timer.participants.includes(me)
  const count = timer.participants.length
  return (
    <section
      className={styles.timer}
      data-phase={timer.phase}
      data-paused={timer.paused || undefined}
      aria-labelledby="timer-heading"
    >
      <div className={styles.timerMain}>
        <div>
          <h2 id="timer-heading" className={styles.phase}>
            {focus ? 'Focus' : 'Break'}
            {timer.paused && <span className={styles.pausedTag}>Paused</span>}
          </h2>
          <p className={styles.round}>
            Round {timer.round} of {timer.rounds}
          </p>
        </div>
        <p className={styles.clock} aria-label={`${Math.ceil(left / 60)} minutes left`}>
          {formatClock(left)}
        </p>
      </div>
      <p className={styles.timerNote}>
        {count === 1 ? '1 person' : `${count} people`} in this timer.{' '}
        {timer.paused
          ? isOwner
            ? 'Paused for everyone, along with their focus sessions. It stops on its own after 2 hours.'
            : `${ownerName ?? 'The owner'} paused the timer${joined && focus ? ', and your focus session with it' : ''}.`
          : joined
            ? focus
              ? 'Your focus session is running and ends with this round.'
              : 'Your next session starts when the break ends.'
            : 'Join to focus together; your time counts towards your stats.'}
      </p>
      {error && <Alert>{error}</Alert>}
      <div className={styles.timerActions}>
        {joined ? (
          <Button variant="ghost" loading={busy} onClick={() => void run(() => roomsApi.leaveTimer(roomId))}>
            Leave timer
          </Button>
        ) : (
          <Button loading={busy} onClick={() => void run(() => roomsApi.joinTimer(roomId))}>
            Join timer
          </Button>
        )}
        {isOwner &&
          (timer.paused ? (
            <Button loading={busy} onClick={() => void run(() => roomsApi.resumeTimer(roomId))}>
              Resume
            </Button>
          ) : (
            <Button variant="ghost" disabled={busy} onClick={() => void run(() => roomsApi.pauseTimer(roomId))}>
              Pause for everyone
            </Button>
          ))}
        {isOwner && (
          <Button
            variant="ghost"
            disabled={busy}
            onClick={() =>
              void run(async () => {
                await roomsApi.stopTimer(roomId)
                return null
              })
            }
          >
            Stop for everyone
          </Button>
        )}
      </div>
    </section>
  )
}

function StartTimerForm({
  busy,
  onStart,
}: {
  busy: boolean
  onStart: (s: { focusMinutes: number; breakMinutes: number; rounds: number }) => void
}) {
  const [focus, setFocus] = useState('25')
  const [rest, setRest] = useState('5')
  const [rounds, setRounds] = useState('4')
  const [error, setError] = useState<string | null>(null)

  function submit(e: FormEvent) {
    e.preventDefault()
    const f = Number(focus)
    const b = Number(rest)
    const r = Number(rounds)
    const ok = (n: number, max: number) => Number.isInteger(n) && n >= 1 && n <= max
    if (!ok(f, 120) || !ok(b, 60) || !ok(r, 12)) {
      setError('Focus 1–120 min, break 1–60 min, 1–12 rounds.')
      return
    }
    setError(null)
    onStart({ focusMinutes: f, breakMinutes: b, rounds: r })
  }

  return (
    <form className={styles.startForm} onSubmit={submit} noValidate>
      <TextField
        label="Focus (min)"
        type="number"
        inputMode="numeric"
        min={1}
        max={120}
        value={focus}
        onChange={(e) => setFocus(e.target.value)}
      />
      <TextField
        label="Break (min)"
        type="number"
        inputMode="numeric"
        min={1}
        max={60}
        value={rest}
        onChange={(e) => setRest(e.target.value)}
      />
      <TextField
        label="Rounds"
        type="number"
        inputMode="numeric"
        min={1}
        max={12}
        value={rounds}
        onChange={(e) => setRounds(e.target.value)}
      />
      <Button type="submit" loading={busy}>
        Start for everyone
      </Button>
      {error && <p className={styles.formError}>{error}</p>}
    </form>
  )
}

// ---- Members -----------------------------------------------------------------------------------

const ORDER = { FOCUSING: 0, PAUSED: 1 } as const

function MembersPanel({ members, me, now }: { members: LiveMember[]; me: string; now: number }) {
  const rank = (m: LiveMember) => (m.presence ? ORDER[m.presence.status] : m.online ? 2 : 3)
  const sorted = [...members].sort((a, b) => rank(a) - rank(b))
  const focusing = members.filter((m) => m.presence?.status === 'FOCUSING').length
  return (
    <section className={styles.panel} aria-labelledby="members-heading">
      <div className={styles.panelHead}>
        <h2 id="members-heading" className={styles.panelTitle}>
          People
        </h2>
        <span className={styles.muted}>
          {focusing === 0 ? 'Nobody focusing right now' : focusing === 1 ? '1 focusing' : `${focusing} focusing`}
        </span>
      </div>
      <ul className={styles.members}>
        {sorted.map((m) => (
          <li
            key={m.userId}
            className={styles.member}
            data-state={m.presence ? m.presence.status.toLowerCase() : m.online ? 'online' : 'away'}
          >
            <span className={styles.avatar} aria-hidden="true">
              {m.name.charAt(0).toUpperCase()}
            </span>
            <div className={styles.memberText}>
              <span className={styles.memberName}>
                {m.name}
                {m.userId === me && <span className={styles.you}> (you)</span>}
                {m.owner && <span className={styles.badge}>Owner</span>}
              </span>
              <span className={styles.status}>{statusText(m, now)}</span>
            </div>
          </li>
        ))}
      </ul>
    </section>
  )
}

function statusText(m: LiveMember, now: number): string {
  const p = m.presence
  if (p?.status === 'FOCUSING') {
    const on = p.taskTitle ? `Focusing on ${p.taskTitle}` : 'Focusing'
    if (p.plannedMinutes == null) return on
    const left = Math.ceil(secondsLeft(p, now) / 60)
    return left <= 0 ? `${on}, finishing up` : `${on}, ${left} min left`
  }
  if (p?.status === 'PAUSED') return p.taskTitle ? `Paused: ${p.taskTitle}` : 'Paused'
  return m.online ? 'In the room' : 'Away'
}

// ---- Leaderboard -------------------------------------------------------------------------------

function LeaderboardPanel({
  leaderboard,
  me,
}: {
  leaderboard: {
    weekStart: string
    entries: { userId: string; name: string; focusMinutes: number }[]
  }
  me: string
}) {
  const max = Math.max(1, ...leaderboard.entries.map((e) => e.focusMinutes))
  const anyone = leaderboard.entries.some((e) => e.focusMinutes > 0)
  return (
    <section className={styles.panel} aria-labelledby="board-heading">
      <div className={styles.panelHead}>
        <h2 id="board-heading" className={styles.panelTitle}>
          This week
        </h2>
        <span className={styles.muted}>
          Since Monday {formatDay(leaderboard.weekStart, { day: 'numeric', month: 'short' })}
        </span>
      </div>
      {!anyone ? (
        <p className={styles.muted}>No focus logged yet this week. Finished sessions show up here.</p>
      ) : (
        <ol className={styles.board}>
          {leaderboard.entries.map((e, i) => (
            <li key={e.userId} className={styles.entry} data-you={e.userId === me || undefined}>
              <span className={styles.rank}>{i + 1}</span>
              <span className={styles.entryName}>
                {e.name}
                {e.userId === me && <span className={styles.you}> (you)</span>}
              </span>
              <span className={styles.bar} aria-hidden="true">
                <span style={{ width: `${(e.focusMinutes / max) * 100}%` }} />
              </span>
              <span className={styles.minutes}>{formatMinutes(e.focusMinutes)}</span>
            </li>
          ))}
        </ol>
      )}
    </section>
  )
}

// ---- Leave -------------------------------------------------------------------------------------

function LeaveDialog({
  name,
  isOwner,
  next,
  onClose,
  onLeave,
}: {
  name: string
  isOwner: boolean
  next?: string
  onClose: () => void
  onLeave: () => Promise<void>
}) {
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)
  return (
    <Dialog title={`Leave ${name}?`} onClose={onClose}>
      <div className={styles.dialog}>
        <p className={styles.muted}>
          {!isOwner
            ? 'You can join again later with the invite code.'
            : next
              ? `${next} will become the owner. You can join again later with the invite code.`
              : 'You’re the last one here, so the room will be deleted.'}
        </p>
        {error && <Alert>{error}</Alert>}
        <div className={styles.dialogActions}>
          <Button variant="ghost" onClick={onClose} disabled={busy}>
            Stay
          </Button>
          <Button
            variant="danger"
            loading={busy}
            onClick={async () => {
              setBusy(true)
              try {
                await onLeave()
              } catch (err) {
                setError(describeError(err).message)
                setBusy(false)
              }
            }}
          >
            Leave room
          </Button>
        </div>
      </div>
    </Dialog>
  )
}
