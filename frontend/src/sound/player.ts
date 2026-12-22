import { readSoundPreferences } from './preferences'
import { SOUND_NOTES, type SoundEvent, type SoundId } from './sounds'

/** Peak gain at full volume; low enough that overlapping notes don't distort. */
const PEAK = 0.3
const SILENT = 0.0001

let context: AudioContext | null = null

/** One shared context: browsers limit how many a page may open, and keep one started by a click allowed to play. */
function audio(): AudioContext {
  context ??= new AudioContext()
  return context
}

/** Browsers allow sound only after a click or key press. Waking audio then lets a timer ring later on its own. */
export function unlockAudio(): () => void {
  const unlock = () => {
    try {
      const ctx = audio()
      if (ctx.state === 'suspended') void ctx.resume().catch(() => {})
    } catch {
      // No audio in this browser.
    }
  }
  window.addEventListener('pointerdown', unlock)
  window.addEventListener('keydown', unlock)
  return () => {
    window.removeEventListener('pointerdown', unlock)
    window.removeEventListener('keydown', unlock)
  }
}

/** Plays the sound the user chose for this event, if any. Never throws: sound is an extra. */
export function playSound(event: SoundEvent): void {
  const preferences = readSoundPreferences()
  if (preferences.enabled) previewSound(preferences.sounds[event], preferences.volume)
}

export function previewSound(sound: SoundId, volume: number): void {
  const notes = SOUND_NOTES[sound]
  if (!notes.length || volume <= 0) return
  try {
    const ctx = audio()
    if (ctx.state === 'suspended') void ctx.resume().catch(() => {})
    const begin = ctx.currentTime + 0.01
    for (const note of notes) {
      const start = begin + note.at
      const end = start + note.length
      const osc = ctx.createOscillator()
      const gain = ctx.createGain()
      osc.type = note.wave ?? 'sine'
      osc.frequency.setValueAtTime(note.pitch, start)
      if (note.slideTo) osc.frequency.exponentialRampToValueAtTime(note.slideTo, end)
      gain.gain.setValueAtTime(SILENT, start)
      gain.gain.exponentialRampToValueAtTime(PEAK * (volume / 100) * (note.level ?? 1), start + 0.01)
      gain.gain.exponentialRampToValueAtTime(SILENT, end)
      osc.connect(gain).connect(ctx.destination)
      osc.start(start)
      osc.stop(end + 0.02)
    }
  } catch {
    // No audio available; the screen still shows what happened.
  }
}
