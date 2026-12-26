import { api } from './client'

export type TelegramStatus = {
  /** False while the server has no working bot. */
  available: boolean
  botUsername?: string
  linked: boolean
  reminders?: boolean
  /** HH:mm, local. */
  reminderTime?: string
}

export const telegramApi = {
  async status(): Promise<TelegramStatus> {
    const { data } = await api.get<TelegramStatus>('/telegram')
    return data
  },
  /** A one-time t.me link that connects whichever chat opens it. */
  async createLink(): Promise<{ url: string; expiresAt: string }> {
    const { data } = await api.post<{ url: string; expiresAt: string }>('/telegram/link')
    return data
  },
  async saveSettings(reminders: boolean, reminderTime: string): Promise<TelegramStatus> {
    const { data } = await api.put<TelegramStatus>('/telegram/settings', { reminders, reminderTime })
    return data
  },
  async unlink(): Promise<void> {
    await api.delete('/telegram/link')
  },
}
