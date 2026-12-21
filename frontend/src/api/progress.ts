import { api } from './client'

export type StreakView = {
  current: number
  longest: number
  freezeTokens: number
  /** Freezes that will be used on days already missed, once a day qualifies again. */
  freezesNeeded: number
  todayCounts: boolean
  thresholdMinutes: number
  maxFreezeTokens: number
  earnEveryDays: number
}

export type BadgeView = { id: string; title: string; description: string; earnedAt?: string }

export type Progress = {
  xp: number
  level: number
  levelStartXp: number
  nextLevelXp: number
  streak: StreakView
  totals: { focusMinutes: number; sessions: number; tasksCompleted: number; activeDays: number }
  badges: BadgeView[]
}

export type HeatmapDay = { date: string; focusMinutes: number; sessions: number; tasksCompleted: number }
export type Heatmap = { year: number; totalMinutes: number; activeDays: number; bestDayMinutes: number; days: HeatmapDay[] }

export type FeedKind = 'SESSION_COMPLETED' | 'TASK_COMPLETED' | 'TASK_MISSED' | 'BADGE_EARNED' | 'LEVEL_UP'
export type FeedItem = {
  id: number
  kind: FeedKind
  occurredAt: string
  taskTitle?: string
  minutes?: number
  date?: string
  badgeId?: string
  badgeTitle?: string
  level?: number
}
export type Feed = { items: FeedItem[]; nextBefore?: number }

export const progressApi = {
  async get(): Promise<Progress> {
    const { data } = await api.get<Progress>('/progress')
    return data
  },
  async heatmap(year?: number): Promise<Heatmap> {
    const { data } = await api.get<Heatmap>('/progress/heatmap', { params: year ? { year } : undefined })
    return data
  },
  async feed(before?: number): Promise<Feed> {
    const { data } = await api.get<Feed>('/progress/feed', { params: before ? { before } : undefined })
    return data
  },
}
