import { useEffect, useState, type FormEvent } from 'react'
import { Link, useNavigate } from 'react-router'
import { describeError } from '../../api/errors'
import { roomsApi, type RoomSummary } from '../../api/rooms'
import { Alert } from '../../components/Alert'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Field'
import { Spinner } from '../../components/Spinner'
import { RoomDemo } from '../../demos/RoomDemo'
import { PageHeader } from '../app/PageHeader'
import styles from './RoomsPage.module.css'

export function RoomsPage() {
  const [rooms, setRooms] = useState<RoomSummary[] | null>(null)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    roomsApi
      .list()
      .then(setRooms)
      .catch((e) => setError(describeError(e).message))
  }, [])

  return (
    <div className={styles.page}>
      <PageHeader
        title="Rooms"
        subtitle="Focus alongside other people: see who's working, share a timer, compare your week."
      />
      {error && <Alert>{error}</Alert>}
      <div className={styles.layout}>
        <section aria-labelledby="your-rooms" className={styles.list}>
          <h2 id="your-rooms" className={styles.heading}>
            Your rooms
          </h2>
          {rooms === null && !error ? (
            <Spinner label="Loading rooms" />
          ) : rooms && rooms.length > 0 ? (
            <ul className={styles.rooms}>
              {rooms.map((r) => (
                <li key={r.id}>
                  <Link to={`/rooms/${r.id}`} className={styles.room}>
                    <span className={styles.roomName}>{r.name}</span>
                    <span className={styles.roomMeta}>
                      {r.memberCount === 1 ? 'Just you' : `${r.memberCount} people`}
                      {r.owner && <span className={styles.badge}>Owner</span>}
                    </span>
                  </Link>
                </li>
              ))}
            </ul>
          ) : (
            <div className={styles.empty}>
              <p>You’re not in any rooms yet. Create one and send the invite code to a friend, or join theirs.</p>
              <div className={styles.example}>
                <p className={styles.exampleTitle}>What a room looks like (an example)</p>
                <RoomDemo />
              </div>
              <ul className={styles.points}>
                <li>Everyone sees who’s focusing, on which task, and how long they have left.</li>
                <li>One shared timer keeps everyone’s focus and breaks in step.</li>
                <li>A weekly leaderboard adds up everyone’s focus time.</li>
              </ul>
            </div>
          )}
        </section>
        <aside className={styles.forms}>
          <CreateRoom />
          <JoinRoom />
        </aside>
      </div>
    </div>
  )
}

function CreateRoom() {
  const navigate = useNavigate()
  const [name, setName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!name.trim()) {
      setError('Give the room a name.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      const room = await roomsApi.create(name.trim())
      navigate(`/rooms/${room.id}`)
    } catch (err) {
      const info = describeError(err)
      setError(info.message || info.fieldErrors.name || null)
      setBusy(false)
    }
  }

  return (
    <form className={styles.form} onSubmit={submit} noValidate>
      <h2 className={styles.heading}>New room</h2>
      <TextField
        label="Room name"
        value={name}
        onChange={(e) => setName(e.target.value)}
        maxLength={80}
        placeholder="e.g. Exam prep"
        error={error ?? undefined}
        autoComplete="off"
      />
      <Button type="submit" loading={busy}>
        Create room
      </Button>
    </form>
  )
}

function JoinRoom() {
  const navigate = useNavigate()
  const [code, setCode] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [busy, setBusy] = useState(false)

  async function submit(e: FormEvent) {
    e.preventDefault()
    if (!code.trim()) {
      setError('Enter the code someone shared with you.')
      return
    }
    setBusy(true)
    setError(null)
    try {
      const room = await roomsApi.join(code)
      navigate(`/rooms/${room.id}`)
    } catch (err) {
      setError(describeError(err).message || 'That code didn’t work.')
      setBusy(false)
    }
  }

  return (
    <form className={styles.form} onSubmit={submit} noValidate>
      <h2 className={styles.heading}>Join a room</h2>
      <TextField
        label="Invite code"
        value={code}
        onChange={(e) => setCode(e.target.value)}
        maxLength={32}
        placeholder="ABCD-EFGH"
        error={error ?? undefined}
        autoComplete="off"
        autoCapitalize="characters"
        spellCheck={false}
        className={styles.code}
      />
      <Button type="submit" variant="ghost" loading={busy}>
        Join room
      </Button>
    </form>
  )
}
