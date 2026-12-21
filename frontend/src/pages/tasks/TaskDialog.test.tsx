import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '../../api/client'
import type { Task } from '../../api/planner'
import { renderAsUser } from '../../test/renderApp'
import { TaskDialog } from './TaskDialog'

const existing: Task = {
  id: 't1',
  title: 'Write spec',
  plannedDate: '2027-03-01',
  estimatedMinutes: 40,
  status: 'TODO',
  priority: 'MEDIUM',
  position: 0,
  rolledOverCount: 0,
  createdAt: '',
}

describe('TaskDialog estimate', () => {
  let mock: MockAdapter
  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onPost('/tasks').reply((c) => [201, { ...existing, id: 't9', ...JSON.parse(c.data) }])
    mock.onPut('/tasks/t1').reply((c) => [200, { ...existing, ...JSON.parse(c.data) }])
  })
  afterEach(() => mock.restore())

  it('saves a custom estimate typed as hours and minutes', async () => {
    const onSaved = vi.fn()
    renderAsUser(<TaskDialog task={null} date="2027-03-01" goals={[]} onClose={() => {}} onSaved={onSaved} />)
    await userEvent.type(screen.getByLabelText('Task'), 'Deep work')
    await userEvent.selectOptions(screen.getByLabelText('Estimate'), 'custom')

    await userEvent.type(screen.getByLabelText('Estimate in minutes'), 'lots')
    await userEvent.click(screen.getByRole('button', { name: /add task|save/i }))
    expect(screen.getByText('Enter minutes from 1 to 1440, like 40 or 1h 30.')).toBeInTheDocument()
    expect(mock.history.post).toHaveLength(0)

    await userEvent.clear(screen.getByLabelText('Estimate in minutes'))
    await userEvent.type(screen.getByLabelText('Estimate in minutes'), '2h 20')
    expect(screen.getByText('2 h 20 min')).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: /add task|save/i }))
    expect(JSON.parse(mock.history.post[0].data)).toMatchObject({ title: 'Deep work', estimatedMinutes: 140 })
    expect(onSaved).toHaveBeenCalled()
  })

  it('opens an existing custom estimate as Custom with its minutes', async () => {
    renderAsUser(<TaskDialog task={existing} date="2027-03-01" goals={[]} onClose={() => {}} onSaved={() => {}} />)
    expect(screen.getByLabelText('Estimate')).toHaveValue('custom')
    expect(screen.getByLabelText('Estimate in minutes')).toHaveValue('40')
    await userEvent.selectOptions(screen.getByLabelText('Estimate'), '60')
    await userEvent.click(screen.getByRole('button', { name: /save/i }))
    expect(JSON.parse(mock.history.put[0].data)).toMatchObject({ estimatedMinutes: 60 })
  })

  it('saves the priority and deadline, and keeps an existing deadline', async () => {
    renderAsUser(
      <TaskDialog task={{ ...existing, priority: 'HIGH', deadline: '2027-03-05' }} date="2027-03-01" goals={[]} onClose={() => {}} onSaved={() => {}} />,
    )
    expect(screen.getByLabelText('Priority')).toHaveValue('HIGH')
    expect(screen.getByLabelText('Deadline')).toHaveValue('2027-03-05')
    await userEvent.selectOptions(screen.getByLabelText('Priority'), 'LOW')
    await userEvent.click(screen.getByRole('button', { name: /save/i }))
    expect(JSON.parse(mock.history.put[0].data)).toMatchObject({ priority: 'LOW', deadline: '2027-03-05' })
  })
})
