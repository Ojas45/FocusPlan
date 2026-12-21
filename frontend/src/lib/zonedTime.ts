/**
 * Instants shown and entered as wall-clock times in the user's time zone (not the browser's).
 * `date` is 'YYYY-MM-DD' and `time` is 'HH:mm'.
 */
import { todayIn, type IsoDate } from './dates'

/** How far `timeZone`'s wall clock is ahead of UTC at instant `ms`, in milliseconds. */
function offsetAt(ms: number, timeZone: string): number {
  const parts = new Intl.DateTimeFormat('en-US', {
    timeZone,
    hourCycle: 'h23',
    year: 'numeric',
    month: '2-digit',
    day: '2-digit',
    hour: '2-digit',
    minute: '2-digit',
    second: '2-digit',
  }).formatToParts(new Date(ms))
  const get = (type: string) => Number(parts.find((p) => p.type === type)?.value)
  const wall = Date.UTC(get('year'), get('month') - 1, get('day'), get('hour'), get('minute'), get('second'))
  return wall - Math.floor(ms / 1000) * 1000
}

/**
 * The instant at which `timeZone`'s clocks show `date` `time`. A time skipped by a DST change resolves to the
 * moment after the gap, the same as the server does.
 */
export function zonedToIso(date: IsoDate, time: string, timeZone: string): string {
  const [y, m, d] = date.split('-').map(Number)
  const [hh, mm] = time.split(':').map(Number)
  const wall = Date.UTC(y, m - 1, d, hh, mm)
  const first = wall - offsetAt(wall, timeZone)
  const second = wall - offsetAt(first, timeZone)
  // In a gap the two guesses disagree; the later one is after the gap.
  return new Date(Math.max(first, second)).toISOString()
}

/** The user's local day an instant falls on. */
export function localDateOf(iso: string, timeZone: string): IsoDate {
  return todayIn(timeZone, new Date(iso))
}

/** "09:30" (or the locale's form) in `timeZone`. */
export function formatTimeIn(iso: string, timeZone: string): string {
  return new Intl.DateTimeFormat(undefined, { timeZone, hour: '2-digit', minute: '2-digit' }).format(new Date(iso))
}

/** Minutes between two instants. */
export function minutesBetween(startIso: string, endIso: string): number {
  return Math.round((Date.parse(endIso) - Date.parse(startIso)) / 60000)
}
