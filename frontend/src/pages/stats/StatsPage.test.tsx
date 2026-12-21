import { fireEvent, screen, within } from '@testing-library/react'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import { renderAsUser } from '../../test/renderApp'
import { StatsPage } from './StatsPage'

describe('StatsPage', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onGet('/stats/today').reply(200, {
      date: '2027-03-03', plannedMinutes: 120, scheduledMinutes: 0, focusMinutes: 50, sessionsCompleted: 2, tasksDone: 1, tasksTotal: 3,
    })
    mock.onGet('/ai/weekly-reviews').reply(200, [])
    mock.onGet('/ai/status').reply(200, { available: true, provider: 'Groq', requestsLeftToday: 5, chatMessagesLeftToday: 40, estimateRatio: 1, estimateSamples: 0 })
    mock.onGet('/planner-settings').reply(200, { dailyFocusLimitMinutes: 240, workStart: '09:00', workEnd: '18:00', weeklyReview: false })
    mock.onGet('/stats/streak').reply(200, { current: 2, longest: 6, thresholdMinutes: 25, todayCounts: true })
    mock.onGet('/stats/week').reply(200, {
      start: '2027-03-01',
      end: '2027-03-07',
      totalMinutes: 130,
      days: [50, 0, 55, 0, 0, 0, 25].map((m, i) => ({ date: `2027-03-0${i + 1}`, focusMinutes: m })),
      goals: [
        { goalId: 'g1', title: 'Ship v1', color: 'petrol', focusMinutes: 80 },
        { focusMinutes: 50 },
      ],
    })
  })

  afterEach(() => mock.restore())

  it('shows today, streaks, and the week by day and by goal', async () => {
    renderAsUser(<StatsPage />)
    const tile = (await screen.findByText('of 2h planned')).parentElement!
    expect(within(tile).getByText('50m')).toBeInTheDocument()
    expect(screen.getByText('Today already counts')).toBeInTheDocument()
    expect(screen.getByText(/2h 10m in total/)).toBeInTheDocument()

    const bars = screen.getByRole('list', { name: 'Focus minutes per day' })
    expect(within(bars).getAllByRole('listitem')).toHaveLength(7)
    expect(within(bars).getByLabelText(/: 55m$/)).toBeInTheDocument()

    expect(screen.getByText('Ship v1')).toBeInTheDocument()
    expect(screen.getByText('No goal')).toBeInTheDocument()
    expect(screen.getByText('1h 20m')).toBeInTheDocument()
  })

  it('shows a bar’s value on keyboard focus, above that bar', async () => {
    renderAsUser(<StatsPage />)
    const bar = await screen.findByLabelText(/: 55m$/)
    fireEvent.focus(bar)
    const tip = within(bar).getByRole('presentation')
    expect(tip).toHaveTextContent('55m')
    expect(tip.style.bottom).toMatch(/^calc\(/)
    fireEvent.blur(bar)
    expect(within(bar).queryByRole('presentation')).not.toBeInTheDocument()
  })
})
