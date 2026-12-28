import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import { todayIn } from '../../lib/dates'
import { renderAsUser } from '../../test/renderApp'
import { FocusPage } from './FocusPage'

const running = {
  id: 's1',
  taskId: 't1',
  status: 'RUNNING',
  plannedMinutes: 25,
  startedAt: '2027-03-01T09:00:00Z',
  focusedSeconds: 600,
  serverTime: '2027-03-01T09:10:00Z',
}

describe('FocusPage', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onGet('/tasks').reply(200, [
      { id: 't1', title: 'Write spec', plannedDate: '2027-03-01', status: 'TODO', position: 0, rolledOverCount: 0, createdAt: '' },
    ])
  })

  afterEach(() => mock.restore())

  it("shows the server's remaining time for a running session", async () => {
    mock.onGet('/focus/sessions/current').reply(200, running)
    renderAsUser(<FocusPage />)
    expect(await screen.findByText('15:00')).toBeInTheDocument()
    expect(await screen.findByText('Write spec')).toBeInTheDocument()
  })

  it('pauses through the server and shows the paused state', async () => {
    mock.onGet('/focus/sessions/current').reply(200, running)
    mock.onPost('/focus/sessions/s1/pause').reply(200, { ...running, status: 'PAUSED', focusedSeconds: 610 })
    renderAsUser(<FocusPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'Pause' }))
    expect(await screen.findByText('Paused')).toBeInTheDocument()
    expect(screen.getByText('14:50')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Resume' })).toBeInTheDocument()
  })

  it('starts a session with the chosen task and length', async () => {
    mock.onGet('/focus/sessions/current').reply(204)
    mock.onPost('/focus/sessions').reply(201, { ...running, focusedSeconds: 0, plannedMinutes: 50 })
    renderAsUser(<FocusPage />)
    await screen.findByRole('option', { name: 'Write spec' })
    await userEvent.selectOptions(screen.getByLabelText('Task'), 't1')
    await userEvent.click(screen.getByLabelText('50 min'))
    await userEvent.click(screen.getByRole('button', { name: 'Start focus' }))
    expect(await screen.findByText('50:00')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ taskId: 't1', plannedMinutes: 50 })
  })

  it('starts a session with a custom length', async () => {
    mock.onGet('/focus/sessions/current').reply(204)
    mock.onPost('/focus/sessions').reply(201, { ...running, focusedSeconds: 0, plannedMinutes: 75 })
    renderAsUser(<FocusPage />)
    await screen.findByRole('option', { name: 'Write spec' })
    await userEvent.click(screen.getByLabelText('Custom'))

    await userEvent.type(screen.getByLabelText('Minutes'), '300')
    await userEvent.click(screen.getByRole('button', { name: 'Start focus' }))
    expect(screen.getByText('Enter minutes from 1 to 240, like 40 or 1h 15.')).toBeInTheDocument()
    expect(mock.history.post).toHaveLength(0)

    await userEvent.clear(screen.getByLabelText('Minutes'))
    await userEvent.type(screen.getByLabelText('Minutes'), '1h 15')
    expect(screen.getByText('1 h 15 min')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Start focus' }))
    expect(await screen.findByText('1:15:00')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ plannedMinutes: 75 })
  })

  it('offers the coming days\' tasks, grouped by day, and uses a task\'s estimate as the length', async () => {
    mock.onGet('/focus/sessions/current').reply(204)
    mock.onGet('/tasks').reply(200, [
      { id: 't2', title: 'Backend lectures', plannedDate: '2099-01-02', estimatedMinutes: 120, status: 'TODO', position: 0, rolledOverCount: 0, createdAt: '' },
      { id: 't3', title: 'Apply for jobs', plannedDate: '2099-01-02', estimatedMinutes: 50, status: 'TODO', position: 1, rolledOverCount: 0, createdAt: '' },
      { id: 't4', title: 'Done already', plannedDate: '2099-01-02', status: 'DONE', position: 2, rolledOverCount: 0, createdAt: '' },
    ])
    mock.onPost('/focus/sessions').reply(201, { ...running, taskId: 't2', focusedSeconds: 0, plannedMinutes: 120 })
    renderAsUser(<FocusPage />)

    const option = await screen.findByRole('option', { name: 'Backend lectures (2h)' })
    expect(option.parentElement?.tagName).toBe('OPTGROUP')
    expect(screen.queryByRole('option', { name: /Done already/ })).not.toBeInTheDocument()
    const params = mock.history.get.find((r) => r.url === '/tasks')!.params
    expect(params.to > params.from).toBe(true)

    await userEvent.selectOptions(screen.getByLabelText('Task'), 't3')
    expect(screen.getByLabelText('50 min')).toBeChecked()
    await userEvent.selectOptions(screen.getByLabelText('Task'), 't2')
    expect(screen.getByLabelText('Custom')).toBeChecked()
    expect(screen.getByLabelText('Minutes')).toHaveValue('120')

    await userEvent.click(screen.getByRole('button', { name: 'Start focus' }))
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ taskId: 't2', plannedMinutes: 120 })
  })

  it('ends a session and offers a break', async () => {
    mock.onGet('/focus/sessions/current').reply(200, running)
    mock.onPost('/focus/sessions/s1/end').reply(200, { ...running, status: 'COMPLETED', focusedSeconds: 1500, endedAt: 'x' })
    mock.onGet('/stats/today').reply(200, { sessionsCompleted: 4 })
    renderAsUser(<FocusPage />)
    await userEvent.click(await screen.findByRole('button', { name: 'End session' }))
    expect(await screen.findByText('Session complete')).toBeInTheDocument()
    expect(screen.getByText(/25m of focus on Write spec/)).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Take a 15 minute break' })).toBeInTheDocument()
  })

  it('offers today’s tasks to pick with one click', async () => {
    mock.onGet('/focus/sessions/current').reply(204)
    mock.onGet('/tasks').reply(200, [
      { id: 't7', title: 'Read chapter', plannedDate: todayIn('UTC'), status: 'TODO', position: 0, rolledOverCount: 0, createdAt: '', estimatedMinutes: 50 },
    ])
    mock.onGet('/stats/today').reply(200, { focusMinutes: 75, sessionsCompleted: 2 })
    renderAsUser(<FocusPage />)
    await userEvent.click(await screen.findByRole('button', { name: /Read chapter/ }))
    expect(screen.getByLabelText('Task')).toHaveValue('t7')
    expect(screen.getByLabelText('50 min')).toBeChecked()
    expect(await screen.findByText('1h 15m of focus in 2 sessions.')).toBeInTheDocument()
  })
})
