/** The browser's time zone, e.g. "Asia/Kolkata". */
export function detectTimezone(): string {
  try {
    return Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC'
  } catch {
    return 'UTC'
  }
}

/** All IANA time zones the browser knows, sorted, always including UTC and the detected zone. */
export function listTimezones(): string[] {
  let zones: string[] = []
  try {
    zones = Intl.supportedValuesOf('timeZone')
  } catch {
    zones = []
  }
  return Array.from(new Set([...zones, 'UTC', detectTimezone()])).sort()
}
