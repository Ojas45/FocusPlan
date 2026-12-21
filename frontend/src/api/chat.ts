import { api } from './client'
import type { Priority } from './planner'

export type ActionType = 'CREATE_TASK' | 'UPDATE_TASK' | 'COMPLETE_TASK' | 'ADD_BLOCK' | 'PLAN_WEEK'
export type ActionStatus = 'PROPOSED' | 'APPLIED' | 'DISMISSED'

/** A change the assistant suggested. Nothing happens until the user applies it. */
export type ChatAction = {
  type: ActionType
  /** What applying it does, in words. */
  summary: string
  status: ActionStatus
  /** What applying it did, when that adds something. */
  result?: string
  taskId?: string
  title?: string
  date?: string
  minutes?: number
  priority?: Priority
}

export type ChatMessage = {
  id: string
  role: 'USER' | 'ASSISTANT'
  content: string
  actions: ChatAction[]
  createdAt: string
}

export type ChatSummary = { id: string; title: string; updatedAt: string }

export type Chat = ChatSummary & { messages: ChatMessage[] }

export type SendResult = { chat: ChatSummary; message: ChatMessage; reply: ChatMessage; messagesLeftToday: number }

const actionUrl = (chatId: string, messageId: string, index: number, what: 'apply' | 'dismiss') =>
  `/ai/chats/${chatId}/messages/${messageId}/actions/${index}/${what}`

export const chatApi = {
  list: () => api.get<ChatSummary[]>('/ai/chats').then((r) => r.data),
  get: (id: string) => api.get<Chat>(`/ai/chats/${id}`).then((r) => r.data),
  remove: (id: string) => api.delete(`/ai/chats/${id}`).then(() => undefined),
  send: (message: string, chatId: string | null) =>
    api.post<SendResult>('/ai/chat', { message, chatId }).then((r) => r.data),
  apply: (chatId: string, messageId: string, index: number) =>
    api.post<ChatMessage>(actionUrl(chatId, messageId, index, 'apply')).then((r) => r.data),
  dismiss: (chatId: string, messageId: string, index: number) =>
    api.post<ChatMessage>(actionUrl(chatId, messageId, index, 'dismiss')).then((r) => r.data),
}
