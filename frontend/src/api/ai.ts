import { api } from './client'
import type { Priority, Task } from './planner'

export type AiStatus = {
  available: boolean
  /** Who answers AI requests, e.g. "Groq". */
  provider: string
  requestsLeftToday: number
  /** Assistant chat messages left today (a separate allowance). */
  chatMessagesLeftToday: number
  /** How long tasks really take compared with estimates; 1 without enough history. */
  estimateRatio: number
  estimateSamples: number
}

export type BreakdownInput = { goal: string; details?: string; deadline: string; goalId?: string | null }

export type ProposedTask = {
  title: string
  /** The AI's estimate. */
  estimatedMinutes: number
  /** The estimate corrected by the user's own history. */
  adjustedMinutes: number
  priority: Priority
  suggestedDate: string
}

export type BreakdownProposal = {
  goal: string
  deadline: string
  goalId?: string
  tasks: ProposedTask[]
  estimateRatio: number
  aiRequestsLeftToday: number
}

export type ConfirmedTask = { title: string; estimatedMinutes: number | null; priority: Priority; plannedDate: string }

export type ReviewContent = {
  headline: string
  summary: string
  wins: string[]
  patterns: string[]
  suggestions: string[]
}

export type WeeklyReview = {
  weekStart: string
  status: 'PENDING' | 'READY' | 'FAILED'
  content?: ReviewContent
  updatedAt: string
}

export const aiApi = {
  async status(): Promise<AiStatus> {
    const { data } = await api.get<AiStatus>('/ai/status')
    return data
  },
  async breakdown(input: BreakdownInput): Promise<BreakdownProposal> {
    const { data } = await api.post<BreakdownProposal>('/ai/breakdown', input)
    return data
  },
  async confirm(goalId: string | null, deadline: string | null, tasks: ConfirmedTask[]): Promise<Task[]> {
    const { data } = await api.post<{ tasks: Task[] }>('/ai/breakdown/confirm', { goalId, deadline, tasks })
    return data.tasks
  },
  async reviews(): Promise<WeeklyReview[]> {
    const { data } = await api.get<WeeklyReview[]>('/ai/weekly-reviews')
    return data
  },
  /** Writes the review now: last week's, or this week's on Sunday, unless a week is given. */
  async writeReview(weekStart?: string): Promise<WeeklyReview> {
    const { data } = await api.post<WeeklyReview>('/ai/weekly-reviews', weekStart ? { weekStart } : {})
    return data
  },
}
