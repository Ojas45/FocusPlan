import { fireEvent, screen } from '@testing-library/react'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import { renderAsUser } from '../../test/renderApp'
import { ProgressPage } from './ProgressPage'

const year = new Date().getUTCFullYear()

describe('ProgressPage', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onGet('/progress').reply(200, {
      xp: 240,
      level: 2,
      levelStartXp: 100,
      nextLevelXp: 300,
      streak: {
        current: 8,
        longest: 8,
        freezeTokens: 1,
        freezesNeeded: 0,
        todayCounts: false,
        thresholdMinutes: 25,
        maxFreezeTokens: 2,
        earnEveryDays: 7,
      },
      totals: { focusMinutes: 300, sessions: 9, tasksCompleted: 4, activeDays: 8 },
      badges: [
        { id: 'FIRST_FOCUS', title: 'First focus', description: 'Finish your first focus session.', earnedAt: `${year}-01-05T10:00:00Z` },
        { id: 'STREAK_30', title: 'Habit formed', description: 'Reach a 30-day streak.' },
      ],
    })
    mock.onGet('/progress/feed').reply(200, {
      items: [
        { id: 3, kind: 'LEVEL_UP', occurredAt: `${year}-01-05T10:00:00Z`, level: 2 },
        { id: 2, kind: 'TASK_COMPLETED', occurredAt: `${year}-01-05T09:00:00Z`, taskTitle: 'Write the report' },
        { id: 1, kind: 'TASK_MISSED', occurredAt: `${year}-01-04T00:05:00Z`, date: `${year}-01-03` },
      ],
    })
    mock.onGet('/progress/heatmap').reply((config) => [
      200,
      {
        year: config.params?.year ?? year,
        totalMinutes: 300,
        activeDays: 2,
        bestDayMinutes: 180,
        days: [
          { date: `${config.params?.year ?? year}-01-05`, focusMinutes: 180, sessions: 4, tasksCompleted: 2 },
          { date: `${config.params?.year ?? year}-01-06`, focusMinutes: 120, sessions: 5, tasksCompleted: 2 },
        ],
      },
    ])
  })

  afterEach(() => mock.restore())

  it('shows level, streak with freezes, badges, the heatmap and the activity feed', async () => {
    renderAsUser(<ProgressPage />)

    expect(await screen.findByRole('heading', { name: '2' })).toBeInTheDocument()
    expect(screen.getByText('240 XP')).toBeInTheDocument()
    expect(screen.getByText(/60 to\s+level 3/)).toBeInTheDocument()
    expect(screen.getByRole('progressbar')).toHaveAttribute('aria-valuenow', '140')

    expect(screen.getByRole('heading', { name: /8 days/ })).toBeInTheDocument()
    expect(screen.getByText(/1 of 2 streak freezes/)).toBeInTheDocument()

    expect(screen.getByText('1 of 2 earned')).toBeInTheDocument()
    expect(screen.getByText('Reach a 30-day streak.')).toBeInTheDocument()
    expect(screen.getByText('Not earned yet')).toBeInTheDocument()

    expect(screen.getByText('Reached level 2')).toBeInTheDocument()
    expect(screen.getByText('Completed “Write the report”')).toBeInTheDocument()
    expect(screen.getByText(/A task wasn’t done on/)).toBeInTheDocument()

    expect(await screen.findByText('5h over 2 days, best day 3h')).toBeInTheDocument()
    expect(screen.getByRole('list', { name: `Days with focus in ${year}` }).children).toHaveLength(2)
  })

  it('moves between years', async () => {
    renderAsUser(<ProgressPage />)
    fireEvent.click(await screen.findByRole('button', { name: String(year - 1) }))
    expect(await screen.findByRole('heading', { name: `Focus in ${year - 1}` })).toBeInTheDocument()
    expect(await screen.findByRole('list', { name: `Days with focus in ${year - 1}` })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: String(year) })).toBeEnabled()
  })
})
