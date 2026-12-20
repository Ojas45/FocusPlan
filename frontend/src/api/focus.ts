import axios from 'axios'
import { api } from './client'

export type FocusStatus = 'RUNNING' | 'PAUSED' | 'COMPLETED' | 'ABANDONED'

export type FocusSession = {
  id: string
  taskId?: string
  status: FocusStatus
  plannedMinutes?: number
  startedAt: string
  endedAt?: string
  /** Seconds of focus as of `serverTime`; the server is the only source of truth. */
  focusedSeconds: number
  serverTime: string
}

export const focusApi = {
  /** The running or paused session, or null. */
  async current(): Promise<FocusSession | null> {
    const res = await api.get<FocusSession>('/focus/sessions/current')
    return res.status === 204 ? null : res.data
  },
  async start(input: { taskId?: string; plannedMinutes?: number }): Promise<FocusSession> {
    const { data } = await api.post<FocusSession>('/focus/sessions', input)
    return data
  },
  async pause(id: string): Promise<FocusSession> {
    const { data } = await api.post<FocusSession>(`/focus/sessions/${id}/pause`)
    return data
  },
  async resume(id: string): Promise<FocusSession> {
    const { data } = await api.post<FocusSession>(`/focus/sessions/${id}/resume`)
    return data
  },
  async end(id: string): Promise<FocusSession> {
    const { data } = await api.post<FocusSession>(`/focus/sessions/${id}/end`)
    return data
  },
}

/** True when the server refused because a session is already in progress (or already ended). */
export function isConflict(error: unknown): boolean {
  return axios.isAxiosError(error) && error.response?.status === 409
}
