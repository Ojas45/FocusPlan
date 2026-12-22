/** Every sound is synthesised in the browser: nothing to download, nothing to license. */

export type SoundEvent = 'timerStart' | 'timerStop' | 'timerDone' | 'taskDone'
export type SoundId = 'none' | 'rise' | 'fall' | 'chime' | 'bell' | 'marimba' | 'sparkle' | 'pop' | 'click' | 'alarm'

/** One note: when it starts and how long it rings (seconds), its pitch (Hz), and an optional pitch to slide to. */
export type Note = { at: number; length: number; pitch: number; slideTo?: number; wave?: OscillatorType; level?: number }

export const SOUND_EVENTS: { id: SoundEvent; label: string }[] = [
  { id: 'timerStart', label: 'Timer starts or resumes' },
  { id: 'timerStop', label: 'Timer paused or stopped' },
  { id: 'timerDone', label: 'Time’s up' },
  { id: 'taskDone', label: 'Task done' },
]

export const SOUND_LABELS: Record<SoundId, string> = {
  none: 'No sound',
  rise: 'Rise',
  fall: 'Fall',
  chime: 'Chime',
  bell: 'Bell',
  marimba: 'Marimba',
  sparkle: 'Sparkle',
  pop: 'Pop',
  click: 'Click',
  alarm: 'Alarm',
}

export const SOUND_NOTES: Record<SoundId, Note[]> = {
  none: [],
  rise: [
    { at: 0, length: 0.18, pitch: 440 },
    { at: 0.1, length: 0.3, pitch: 660 },
  ],
  fall: [
    { at: 0, length: 0.18, pitch: 587 },
    { at: 0.1, length: 0.32, pitch: 392 },
  ],
  chime: [
    { at: 0, length: 0.55, pitch: 660 },
    { at: 0.18, length: 0.7, pitch: 880 },
  ],
  bell: [
    { at: 0, length: 1.6, pitch: 784 },
    { at: 0, length: 1.0, pitch: 1568, level: 0.35 },
    { at: 0, length: 0.6, pitch: 2352, level: 0.15 },
  ],
  marimba: [
    { at: 0, length: 0.25, pitch: 523, wave: 'triangle' },
    { at: 0.11, length: 0.25, pitch: 659, wave: 'triangle' },
    { at: 0.22, length: 0.4, pitch: 784, wave: 'triangle' },
  ],
  sparkle: [
    { at: 0, length: 0.15, pitch: 1047, level: 0.7 },
    { at: 0.07, length: 0.15, pitch: 1319, level: 0.7 },
    { at: 0.14, length: 0.4, pitch: 1760, level: 0.7 },
  ],
  pop: [{ at: 0, length: 0.12, pitch: 320, slideTo: 760 }],
  click: [{ at: 0, length: 0.04, pitch: 1400, wave: 'triangle' }],
  alarm: [0, 0.2, 0.4, 0.9, 1.1, 1.3].map((at) => ({ at, length: 0.14, pitch: 988, wave: 'triangle' as const })),
}
