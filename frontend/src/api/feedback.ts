import { api } from './client'

export type FeedbackKind = 'IDEA' | 'PROBLEM' | 'OTHER'

export type Feedback = {
  id: string
  kind: FeedbackKind
  message: string
  /** The section it was sent from, e.g. "/rooms". */
  page?: string
  email: string
  createdAt: string
}

export const feedbackApi = {
  async send(kind: FeedbackKind, message: string, page: string): Promise<void> {
    await api.post('/feedback', { kind, message, page })
  },
  /** Only for the site's owner; anyone else gets a 404. */
  async inbox(): Promise<Feedback[]> {
    const { data } = await api.get<Feedback[]>('/feedback')
    return data
  },
}
