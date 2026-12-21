/** An emoji per badge, shown beside its name. Unknown ids get a plain medal. */
const ART: Record<string, string> = {
  FIRST_FOCUS: '🎯',
  FIRST_TASK: '✅',
  STREAK_3: '🔥',
  STREAK_7: '📅',
  STREAK_30: '🏆',
  DEEP_DAY: '🌊',
  FOCUS_10H: '⏳',
  FOCUS_50H: '⌛',
  FOCUS_100H: '💯',
  TASKS_25: '📋',
  TASKS_100: '🏁',
  LEVEL_5: '⭐',
  LEVEL_10: '🌟',
}

export function badgeArt(id: string | undefined): string {
  return (id && ART[id]) || '🏅'
}
