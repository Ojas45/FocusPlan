import { api } from './client'

export const GOAL_COLORS = ['petrol', 'sage', 'mist', 'ochre', 'rose', 'slate'] as const
export type GoalColor = (typeof GOAL_COLORS)[number]

export type Goal = {
  id: string
  title: string
  color: GoalColor
  archived: boolean
  createdAt: string
}

export type TaskStatus = 'TODO' | 'DONE' | 'SKIPPED'

export const PRIORITIES = ['HIGH', 'MEDIUM', 'LOW'] as const
export type Priority = (typeof PRIORITIES)[number]
export const PRIORITY_LABELS: Record<Priority, string> = { HIGH: 'High', MEDIUM: 'Medium', LOW: 'Low' }

export type Task = {
  id: string
  title: string
  notes?: string
  /** The user's local day, YYYY-MM-DD. */
  plannedDate: string
  estimatedMinutes?: number
  goalId?: string
  status: TaskStatus
  priority: Priority
  /** The last local day it should be done by, YYYY-MM-DD. */
  deadline?: string
  position: number
  rolledOverCount: number
  completedAt?: string
  createdAt: string
}

export type TaskInput = {
  title: string
  notes?: string | null
  plannedDate: string
  estimatedMinutes?: number | null
  goalId?: string | null
  position?: number
  /** Omitted keeps the current priority. */
  priority?: Priority
  /** Omitted or null clears the deadline. */
  deadline?: string | null
}

export type GoalInput = { title: string; color: GoalColor; archived?: boolean }

export const plannerApi = {
  async goals(includeArchived = false): Promise<Goal[]> {
    const { data } = await api.get<Goal[]>('/goals', { params: { includeArchived } })
    return data
  },
  async createGoal(input: GoalInput): Promise<Goal> {
    const { data } = await api.post<Goal>('/goals', input)
    return data
  },
  async updateGoal(id: string, input: GoalInput): Promise<Goal> {
    const { data } = await api.put<Goal>(`/goals/${id}`, input)
    return data
  },
  async deleteGoal(id: string): Promise<void> {
    await api.delete(`/goals/${id}`)
  },

  /** Tasks planned from `from` to `to`, inclusive. */
  async tasks(from: string, to: string): Promise<Task[]> {
    const { data } = await api.get<Task[]>('/tasks', { params: { from, to } })
    return data
  },
  async createTask(input: TaskInput): Promise<Task> {
    const { data } = await api.post<Task>('/tasks', input)
    return data
  },
  async updateTask(id: string, input: TaskInput): Promise<Task> {
    const { data } = await api.put<Task>(`/tasks/${id}`, input)
    return data
  },
  async moveTask(id: string, date: string, position?: number): Promise<Task> {
    const { data } = await api.post<Task>(`/tasks/${id}/move`, { date, position })
    return data
  },
  async setStatus(id: string, action: 'complete' | 'skip' | 'reopen'): Promise<Task> {
    const { data } = await api.post<Task>(`/tasks/${id}/${action}`)
    return data
  },
  async deleteTask(id: string): Promise<void> {
    await api.delete(`/tasks/${id}`)
  },
}

/** The same fields the server expects on a full update, taken from an existing task. */
export function taskToInput(task: Task): TaskInput {
  return {
    title: task.title,
    notes: task.notes ?? null,
    plannedDate: task.plannedDate,
    estimatedMinutes: task.estimatedMinutes ?? null,
    goalId: task.goalId ?? null,
    priority: task.priority,
    deadline: task.deadline ?? null,
  }
}
