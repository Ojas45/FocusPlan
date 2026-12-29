const DAYS: Record<string, string> = {
  Mon: 'Monday',
  Tue: 'Tuesday',
  Wed: 'Wednesday',
  Thu: 'Thursday',
  Fri: 'Friday',
  Sat: 'Saturday',
  Sun: 'Sunday',
}
const MONTHS: Record<string, string> = {
  Jan: 'January',
  Feb: 'February',
  Mar: 'March',
  Apr: 'April',
  Jun: 'June',
  Jul: 'July',
  Aug: 'August',
  Sep: 'September',
  Oct: 'October',
  Nov: 'November',
  Dec: 'December',
}

const amount = (n: string, unit: string) => `${n} ${unit}${Number(n) === 1 ? '' : 's'}`

/** Written the way it should be said: voices read "1h 30m" as letters or metres, and "FocusPlan" as one odd word. */
export function spokenText(text: string): string {
  return text
    .replaceAll('**', '')
    .replace(/(\d{1,2}:\d{2})\s*[-–—]\s*(?=\d{1,2}:\d{2})/g, '$1 to ')
    .replace(/(\d+(?:\.\d+)?)\s?(?:hours?|hrs?|h)(?![a-z])\s?(?=\d)/g, (_, n: string) => `${amount(n, 'hour')} `)
    .replace(/(\d+(?:\.\d+)?)\s?(?:hrs?|h)(?![A-Za-z])/g, (_, n: string) => amount(n, 'hour'))
    .replace(/(\d+(?:\.\d+)?)\s?(?:mins?|m)(?![A-Za-z])/g, (_, n: string) => amount(n, 'minute'))
    .replace(/\b(Mon|Tue|Wed|Thu|Fri|Sat|Sun)(?=,? \d)/g, (d) => DAYS[d])
    .replace(/(\d )(Jan|Feb|Mar|Apr|Jun|Jul|Aug|Sep|Oct|Nov|Dec)\b/g, (_, n: string, m: string) => n + MONTHS[m])
    .replace(/FocusPlan/gi, 'Focus Plan')
}
