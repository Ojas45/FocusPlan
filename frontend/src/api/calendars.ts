import { api, API_ORIGIN } from './client'

export type ImportedCalendar = {
  id: string
  name: string
  lastSyncedAt?: string
  /** Why the last sync failed; missing when it worked. */
  lastError?: string
  /** Meetings from now to 60 days ahead. */
  upcoming: number
}

export type Calendars = { feedOn: boolean; imports: ImportedCalendar[] }

export const calendarsApi = {
  async get(): Promise<Calendars> {
    const { data } = await api.get<Calendars>('/calendars')
    return data
  },
  /** The full private address. It can't be shown again; any earlier one stops working. */
  async createFeed(): Promise<string> {
    const { data } = await api.post<{ path: string }>('/calendars/feed')
    return `${API_ORIGIN || window.location.origin}${data.path}`
  },
  async turnOffFeed(): Promise<void> {
    await api.delete('/calendars/feed')
  },
  async add(url: string): Promise<ImportedCalendar> {
    const { data } = await api.post<ImportedCalendar>('/calendars/imports', { url })
    return data
  },
  async sync(id: string): Promise<ImportedCalendar> {
    const { data } = await api.post<ImportedCalendar>(`/calendars/imports/${id}/sync`)
    return data
  },
  async remove(id: string): Promise<void> {
    await api.delete(`/calendars/imports/${id}`)
  },
}
