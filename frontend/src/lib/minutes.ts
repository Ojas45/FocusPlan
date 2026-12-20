/**
 * Reads a whole number of minutes typed by the user, or null if it isn't one in 1..max.
 * Accepts plain minutes ("40") and hours with minutes ("1h 20", "1h20m", "2h", "1:30").
 */
export function parseMinutes(text: string, max: number): number | null {
  const s = text.trim().toLowerCase()
  let minutes: number
  let m: RegExpMatchArray | null
  if (/^\d+$/.test(s)) {
    minutes = Number(s)
  } else if ((m = s.match(/^(\d+):([0-5]\d)$/))) {
    minutes = Number(m[1]) * 60 + Number(m[2])
  } else if ((m = s.match(/^(\d+)\s*h(?:\s*(\d+)\s*m?)?$/))) {
    minutes = Number(m[1]) * 60 + Number(m[2] ?? 0)
  } else if ((m = s.match(/^(\d+)\s*m(?:in)?$/))) {
    minutes = Number(m[1])
  } else {
    return null
  }
  return minutes >= 1 && minutes <= max ? minutes : null
}

/** 40 → "40 min", 60 → "1 h", 90 → "1 h 30 min". */
export function describeMinutes(m: number): string {
  if (m < 60) return `${m} min`
  return m % 60 === 0 ? `${m / 60} h` : `${Math.floor(m / 60)} h ${m % 60} min`
}
