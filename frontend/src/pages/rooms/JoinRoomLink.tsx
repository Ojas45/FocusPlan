import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate, useParams } from 'react-router'
import { describeError } from '../../api/errors'
import { roomsApi } from '../../api/rooms'
import { Alert } from '../../components/Alert'
import { FullPageSpinner } from '../../components/Spinner'
import styles from './RoomsPage.module.css'

/** /rooms/join/:code — an invite link. Logged-out visitors log in first and come back here. */
export function JoinRoomLink() {
  const { code = '' } = useParams()
  const navigate = useNavigate()
  const [error, setError] = useState<string | null>(null)
  const started = useRef(false)

  useEffect(() => {
    if (started.current) return
    started.current = true
    roomsApi
      .join(code)
      .then((room) => navigate(`/rooms/${room.id}`, { replace: true }))
      .catch((e) => setError(describeError(e).message || 'That invite link didn’t work.'))
  }, [code, navigate])

  if (!error) return <FullPageSpinner />
  return (
    <div className={styles.page}>
      <Alert>{error}</Alert>
      <p>
        <Link to="/rooms">Go to your rooms</Link>
      </p>
    </div>
  )
}
