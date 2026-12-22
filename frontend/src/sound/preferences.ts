import { SOUND_EVENTS, SOUND_LABELS, type SoundEvent, type SoundId } from './sounds'

/** Kept per browser, like the theme: a phone and an office laptop usually want different sounds. */
export type SoundPreferences = {
  enabled: boolean
  /** 0 to 100. */
  volume: number
  sounds: Record<SoundEvent, SoundId>
}

const STORAGE_KEY = 'focusplan.sounds'

export const DEFAULT_SOUNDS: SoundPreferences = {
  enabled: true,
  volume: 60,
  sounds: { timerStart: 'rise', timerStop: 'fall', timerDone: 'chime', taskDone: 'sparkle' },
}

/** Anything missing or unknown in storage falls back to its default. */
export function readSoundPreferences(): SoundPreferences {
  try {
    const saved = JSON.parse(localStorage.getItem(STORAGE_KEY) ?? '{}') as Partial<SoundPreferences>
    const sounds = { ...DEFAULT_SOUNDS.sounds }
    for (const { id } of SOUND_EVENTS) {
      const choice = saved.sounds?.[id]
      if (choice && Object.hasOwn(SOUND_LABELS, choice)) sounds[id] = choice
    }
    const volume =
      typeof saved.volume === 'number' && saved.volume >= 0 && saved.volume <= 100 ? saved.volume : DEFAULT_SOUNDS.volume
    return { enabled: saved.enabled !== false, volume, sounds }
  } catch {
    return DEFAULT_SOUNDS
  }
}

/** Returns false when the browser won't store it. */
export function saveSoundPreferences(preferences: SoundPreferences): boolean {
  try {
    localStorage.setItem(STORAGE_KEY, JSON.stringify(preferences))
    return true
  } catch {
    return false
  }
}
