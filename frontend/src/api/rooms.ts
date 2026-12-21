import { api } from './client'

export type RoomSummary = {
  id: string
  name: string
  owner: boolean
  memberCount: number
}

/** What a member is doing, as of `serverTime`. While FOCUSING, `remainingSeconds` counts down. */
export type Presence = {
  status: 'FOCUSING' | 'PAUSED'
  taskTitle?: string
  plannedMinutes?: number
  remainingSeconds?: number
  focusedSeconds: number
  serverTime: string
}

export type Member = {
  userId: string
  name: string
  owner: boolean
  online: boolean
  presence?: Presence | null
}

export type LeaderboardEntry = {
  userId: string
  name: string
  focusMinutes: number
}
export type Leaderboard = { weekStart: string; entries: LeaderboardEntry[] }

export type RoomTimer = {
  phase: 'FOCUS' | 'BREAK'
  round: number
  rounds: number
  focusMinutes: number
  breakMinutes: number
  phaseStartedAt: string
  phaseEndsAt: string
  /** Seconds left in this phase as of `serverTime`; frozen while paused. */
  remainingSeconds: number
  paused: boolean
  participants: string[]
  serverTime: string
}

export type RoomDetail = {
  id: string
  name: string
  inviteCode: string
  ownerId: string
  timezone: string
  members: Member[]
  timer?: RoomTimer | null
  leaderboard: Leaderboard
  serverTime: string
}

export type TimerSettings = {
  focusMinutes: number
  breakMinutes: number
  rounds: number
}

export const roomsApi = {
  async list(): Promise<RoomSummary[]> {
    return (await api.get<RoomSummary[]>('/rooms')).data
  },
  async create(name: string): Promise<RoomDetail> {
    return (await api.post<RoomDetail>('/rooms', { name })).data
  },
  async join(inviteCode: string): Promise<RoomDetail> {
    return (await api.post<RoomDetail>('/rooms/join', { inviteCode })).data
  },
  async get(id: string): Promise<RoomDetail> {
    return (await api.get<RoomDetail>(`/rooms/${id}`)).data
  },
  async leave(id: string): Promise<void> {
    await api.post(`/rooms/${id}/leave`)
  },
  async startTimer(id: string, settings: TimerSettings): Promise<RoomTimer> {
    return (await api.post<RoomTimer>(`/rooms/${id}/timer`, settings)).data
  },
  async pauseTimer(id: string): Promise<RoomTimer> {
    return (await api.post<RoomTimer>(`/rooms/${id}/timer/pause`)).data
  },
  async resumeTimer(id: string): Promise<RoomTimer> {
    return (await api.post<RoomTimer>(`/rooms/${id}/timer/resume`)).data
  },
  async stopTimer(id: string): Promise<void> {
    await api.delete(`/rooms/${id}/timer`)
  },
  async joinTimer(id: string): Promise<RoomTimer> {
    return (await api.post<RoomTimer>(`/rooms/${id}/timer/join`)).data
  },
  async leaveTimer(id: string): Promise<RoomTimer> {
    return (await api.post<RoomTimer>(`/rooms/${id}/timer/leave`)).data
  },
}

/** "ABCDEFGH" → "ABCD-EFGH", easier to read out. */
export function formatInviteCode(code: string): string {
  return code.length === 8 ? `${code.slice(0, 4)}-${code.slice(4)}` : code
}
