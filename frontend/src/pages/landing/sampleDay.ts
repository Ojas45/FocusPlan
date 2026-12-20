export type BlockKind = 'plan' | 'focus' | 'meeting' | 'break'

export type DayBlock = {
  start: string // "HH:MM"
  end: string
  title: string
  kind: BlockKind
}

/** An example day shown on the landing page. */
export const SAMPLE_DAY: DayBlock[] = [
  { start: '07:30', end: '08:00', title: 'Plan the day', kind: 'plan' },
  { start: '09:00', end: '11:00', title: 'Draft the Q1 proposal', kind: 'focus' },
  { start: '11:00', end: '11:30', title: 'Team stand-up', kind: 'meeting' },
  { start: '12:30', end: '13:15', title: 'Lunch', kind: 'break' },
  { start: '13:30', end: '15:00', title: 'Review pull requests', kind: 'focus' },
  { start: '15:30', end: '16:00', title: '1:1 with Priya', kind: 'meeting' },
  { start: '16:00', end: '17:30', title: 'Write release notes', kind: 'focus' },
  { start: '17:30', end: '18:00', title: 'Look back on today', kind: 'plan' },
  { start: '19:00', end: '20:00', title: 'Run', kind: 'break' },
]

export const DAY_START_HOUR = 7
export const DAY_END_HOUR = 23

export function toMinutes(hhmm: string): number {
  const [h, m] = hhmm.split(':').map(Number)
  return h * 60 + m
}
