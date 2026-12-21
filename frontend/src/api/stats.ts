import { api } from './client'
import type { GoalColor } from './planner'

export type TodayStats = {
  date: string
  plannedMinutes: number
  scheduledMinutes: number
  focusMinutes: number
  sessionsCompleted: number
  tasksDone: number
  tasksTotal: number
}

export type DayFocus = { date: string; focusMinutes: number }
export type GoalFocus = { goalId?: string; title?: string; color?: GoalColor; focusMinutes: number }
export type WeekStats = { start: string; end: string; totalMinutes: number; days: DayFocus[]; goals: GoalFocus[] }
export type StreakStats = {
  current: number
  longest: number
  thresholdMinutes: number
  todayCounts: boolean
  freezeTokens?: number
}

export const statsApi = {
  async today(): Promise<TodayStats> {
    const { data } = await api.get<TodayStats>('/stats/today')
    return data
  },
  async week(start?: string): Promise<WeekStats> {
    const { data } = await api.get<WeekStats>('/stats/week', { params: start ? { start } : undefined })
    return data
  },
  async streak(): Promise<StreakStats> {
    const { data } = await api.get<StreakStats>('/stats/streak')
    return data
  },
}
