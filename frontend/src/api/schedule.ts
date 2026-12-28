import { api } from './client'

export type BlockKind = 'PLAN' | 'BUSY' | 'PREFERRED'

export type TimeBlock = {
  id: string
  title: string
  startAt: string
  endAt: string
  taskId?: string
  kind: BlockKind
  /** Placed by the auto-scheduler, which may move it again. */
  auto: boolean
  /** Copied from an imported calendar, so it can only be changed there. */
  calendarId?: string
}

export type TimeBlockInput = { title: string; startAt: string; endAt: string; taskId?: string | null; kind: BlockKind }

export type PlannerSettings = {
  dailyFocusLimitMinutes: number
  /** HH:mm, local. */
  workStart: string
  workEnd: string
  weeklyReview: boolean
}

export type PlacedBlock = { taskId: string; title: string; startAt: string; endAt: string }

export type ScheduleResult = {
  from: string
  to: string
  applied: boolean
  blocks: PlacedBlock[]
  unplaced: { taskId: string; title: string; minutesLeft: number }[]
  lateTaskIds: string[]
  removedBlocks: number
  dailyFocusLimitMinutes: number
}

export const scheduleApi = {
  /** Blocks overlapping the user's local days `from` to `to`, inclusive. */
  async blocks(from: string, to: string): Promise<TimeBlock[]> {
    const { data } = await api.get<TimeBlock[]>('/time-blocks', { params: { from, to } })
    return data
  },
  async createBlock(input: TimeBlockInput): Promise<TimeBlock> {
    const { data } = await api.post<TimeBlock>('/time-blocks', input)
    return data
  },
  async deleteBlock(id: string): Promise<void> {
    await api.delete(`/time-blocks/${id}`)
  },
  async settings(): Promise<PlannerSettings> {
    const { data } = await api.get<PlannerSettings>('/planner-settings')
    return data
  },
  async saveSettings(settings: PlannerSettings): Promise<PlannerSettings> {
    const { data } = await api.put<PlannerSettings>('/planner-settings', settings)
    return data
  },
  /** Plans unscheduled tasks into free time; `dryRun` only previews. */
  async autoSchedule(days: number, dryRun: boolean): Promise<ScheduleResult> {
    const { data } = await api.post<ScheduleResult>('/schedule/auto', { days, dryRun })
    return data
  },
}
