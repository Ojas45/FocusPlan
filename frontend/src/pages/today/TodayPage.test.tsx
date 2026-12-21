import { screen, waitFor, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import type { Task } from '../../api/planner'
import { todayIn } from '../../lib/dates'
import { renderAsUser } from '../../test/renderApp'
import { TodayPage } from './TodayPage'

const today = todayIn('UTC')
const task = (over: Partial<Task>): Task => ({
  id: 't1',
  title: 'Write spec',
  plannedDate: today,
  status: 'TODO',
  priority: 'MEDIUM',
  position: 0,
  rolledOverCount: 0,
  createdAt: '2027-03-01T08:00:00Z',
  ...over,
})

describe('TodayPage', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onGet('/goals').reply(200, [{ id: 'g1', title: 'Ship v1', color: 'petrol', archived: false, createdAt: '' }])
    mock.onGet('/tasks').reply(200, [
      task({ id: 't1', title: 'Write spec', estimatedMinutes: 45, goalId: 'g1', rolledOverCount: 2 }),
      task({ id: 't2', title: 'Review PRs', position: 1 }),
      task({ id: 't3', title: 'Old thing', status: 'DONE', position: 2 }),
    ])
    mock.onGet('/stats/today').reply(200, {
      date: today, plannedMinutes: 45, scheduledMinutes: 0, focusMinutes: 30, sessionsCompleted: 1, tasksDone: 1, tasksTotal: 3,
    })
    mock.onGet('/stats/streak').reply(200, { current: 3, longest: 5, thresholdMinutes: 25, todayCounts: true })
    mock.onGet('/focus/sessions/current').reply(204)
  })

  afterEach(() => mock.restore())

  it("lists today's open tasks with their details", async () => {
    renderAsUser(<TodayPage />)
    const list = await screen.findByRole('list', { name: 'Tasks for today' })
    const items = within(list).getAllByRole('listitem')
    expect(items).toHaveLength(2)
    expect(within(items[0]).getByText('Ship v1')).toBeInTheDocument()
    expect(within(items[0]).getByText('45m')).toBeInTheDocument()
    expect(within(items[0]).getByText('Carried over 2 times')).toBeInTheDocument()
    expect(screen.getByText('3 days')).toBeInTheDocument()
    expect(screen.getByText(/Done and skipped/)).toBeInTheDocument()
  })

  it('marks a task done and moves it out of the open list', async () => {
    mock.onPost('/tasks/t2/complete').reply(200, task({ id: 't2', title: 'Review PRs', status: 'DONE', position: 1 }))
    renderAsUser(<TodayPage />)
    await userEvent.click(await screen.findByRole('checkbox', { name: 'Mark Review PRs done' }))
    const list = screen.getByRole('list', { name: 'Tasks for today' })
    await waitFor(() => expect(within(list).queryByText('Review PRs')).not.toBeInTheDocument())
    expect(mock.history.post.map((r) => r.url)).toContain('/tasks/t2/complete')
  })

  it('adds a task for today', async () => {
    mock.onPost('/tasks').reply((config) => [201, task({ id: 't9', ...JSON.parse(config.data) })])
    renderAsUser(<TodayPage />)
    await screen.findByRole('list', { name: 'Tasks for today' })
    await userEvent.type(screen.getByLabelText('New task for today'), 'Call the bank')
    await userEvent.click(screen.getByRole('button', { name: 'Add' }))
    expect(await screen.findByText('Call the bank')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toMatchObject({ title: 'Call the bank', plannedDate: today, estimatedMinutes: 25 })
  })

  it("starts a focus session as long as the task's estimate and opens the timer", async () => {
    mock.onPost('/focus/sessions').reply(201, {
      id: 's1', taskId: 't1', status: 'RUNNING', plannedMinutes: 45, startedAt: '', focusedSeconds: 0, serverTime: '',
    })
    renderAsUser(<TodayPage />)
    const row = (await screen.findByText('Write spec')).closest('li')!
    await userEvent.click(within(row).getByRole('button', { name: 'Start focus' }))
    expect(await screen.findByText('Focus page')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ taskId: 't1', plannedMinutes: 45 })
  })

  it('uses 25 minutes for a task without an estimate', async () => {
    mock.onPost('/focus/sessions').reply(201, {
      id: 's1', taskId: 't2', status: 'RUNNING', plannedMinutes: 25, startedAt: '', focusedSeconds: 0, serverTime: '',
    })
    renderAsUser(<TodayPage />)
    const row = (await screen.findByText('Review PRs')).closest('li')!
    await userEvent.click(within(row).getByRole('button', { name: 'Start focus' }))
    expect(await screen.findByText('Focus page')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ taskId: 't2', plannedMinutes: 25 })
  })
})
