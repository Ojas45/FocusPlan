import { useEffect, useRef } from 'react'
import type { RoomTimer } from '../api/rooms'
import { playSound } from '../sound/player'
import type { SoundEvent } from '../sound/sounds'

type Snapshot = Pick<RoomTimer, 'phase' | 'round' | 'rounds' | 'paused' | 'participants' | 'phaseEndsAt'>

/** What a change in the group timer should sound like to `me`; null for changes that aren't theirs. */
export function roomTimerSound(before: Snapshot | null, after: Snapshot | null, me: string, now: number): SoundEvent | null {
  const wasIn = before?.participants.includes(me) ?? false
  const isIn = after?.participants.includes(me) ?? false
  if (!wasIn && !isIn) return null
  if (!wasIn) return after!.paused ? null : 'timerStart'
  if (!after) {
    // Over: either the last round ran out, or someone stopped it early. Allow for clocks being a little apart.
    const ranOut = !before!.paused && now >= Date.parse(before!.phaseEndsAt) - 3000
    return ranOut ? 'timerDone' : 'timerStop'
  }
  if (!isIn) return 'timerStop'
  if (before!.phase !== after.phase || before!.round !== after.round) return 'timerDone'
  if (before!.paused !== after.paused) return after.paused ? 'timerStop' : 'timerStart'
  return null
}

/** Plays sounds as the group timer changes. `timer` is undefined until the room has loaded. */
export function useRoomTimerSounds(timer: Snapshot | null | undefined, me: string): void {
  const previous = useRef<Snapshot | null | undefined>(undefined)
  useEffect(() => {
    const before = previous.current
    previous.current = timer
    // The first state is how things already were, not something that just happened.
    if (before === undefined || timer === undefined) return
    const sound = roomTimerSound(before, timer, me, Date.now())
    if (sound) playSound(sound)
  }, [timer, me])
}
