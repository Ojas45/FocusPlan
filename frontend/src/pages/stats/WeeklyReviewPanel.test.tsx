import { fireEvent, screen } from '@testing-library/react'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import { renderAsUser } from '../../test/renderApp'
import { WeeklyReviewPanel } from './WeeklyReviewPanel'

const settings = { dailyFocusLimitMinutes: 240, workStart: '09:00', workEnd: '18:00', weeklyReview: false }
const review = (weekStart: string, headline: string) => ({
  weekStart,
  status: 'READY',
  updatedAt: '',
  content: { headline, summary: 'You focused 6 hours.', wins: ['Tuesday was strong'], patterns: ['Mornings work'], suggestions: ['Start Monday early'] },
})

describe('WeeklyReviewPanel', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onGet('/ai/status').reply(200, { available: true, provider: 'Groq', requestsLeftToday: 5, chatMessagesLeftToday: 40, estimateRatio: 1, estimateSamples: 0 })
    mock.onGet('/planner-settings').reply(200, settings)
    mock.onGet('/ai/weekly-reviews').reply(200, [review('2027-03-01', 'A steady week')])
  })

  afterEach(() => mock.restore())

  it('shows the latest review', async () => {
    renderAsUser(<WeeklyReviewPanel />)
    expect(await screen.findByRole('heading', { name: 'A steady week' })).toBeInTheDocument()
    expect(screen.getByText(/^(Mar 1 – Mar 7|1 Mar – 7 Mar)$/)).toBeInTheDocument()
    expect(screen.getByText('Tuesday was strong')).toBeInTheDocument()
    expect(screen.getByRole('heading', { name: 'Try next week' })).toBeInTheDocument()
  })

  it('writes a review on request', async () => {
    mock.onGet('/ai/weekly-reviews').reply(200, [])
    mock.onPost('/ai/weekly-reviews').reply(200, review('2027-03-08', 'Back on track'))
    renderAsUser(<WeeklyReviewPanel />)
    fireEvent.click(await screen.findByRole('button', { name: 'Write my review' }))
    expect(await screen.findByRole('heading', { name: 'Back on track' })).toBeInTheDocument()
  })

  it('turns Sunday reviews on, saying what is sent', async () => {
    mock.onPut('/planner-settings').reply((config) => [200, JSON.parse(config.data)])
    renderAsUser(<WeeklyReviewPanel />)
    const box = await screen.findByRole('checkbox', { name: /every Sunday evening/ })
    expect(screen.getByText(/Task names and notes are never sent/)).toBeInTheDocument()
    expect(screen.getByText(/task counts\) to Groq\./)).toBeInTheDocument()
    fireEvent.click(box)
    await screen.findByRole('checkbox', { checked: true })
    expect(JSON.parse(mock.history.put[0].data)).toEqual({ ...settings, weeklyReview: true })
  })

  it('stays quiet about AI when it isn’t set up', async () => {
    mock.onGet('/ai/status').reply(200, { available: false, provider: 'the AI provider', requestsLeftToday: 0, chatMessagesLeftToday: 40, estimateRatio: 1, estimateSamples: 0 })
    renderAsUser(<WeeklyReviewPanel />)
    expect(await screen.findByText('AI reviews aren’t set up on this server yet.')).toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
    expect(screen.queryByRole('checkbox')).not.toBeInTheDocument()
  })
})
