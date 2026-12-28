import { fireEvent, screen, within } from '@testing-library/react'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import { addDays, todayIn } from '../../lib/dates'
import { zonedToIso } from '../../lib/zonedTime'
import { renderAsUser } from '../../test/renderApp'
import { SchedulePage } from './SchedulePage'

const ZONE = 'Asia/Kolkata'
const today = todayIn(ZONE)
const tomorrow = addDays(today, 1)

describe('SchedulePage', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onGet('/planner-settings').reply(200, {
      dailyFocusLimitMinutes: 240, workStart: '09:00', workEnd: '18:00', weeklyReview: false,
    })
    mock.onGet('/time-blocks').reply(200, [
      { id: 'b1', title: 'Lecture', startAt: zonedToIso(tomorrow, '10:00', ZONE), endAt: zonedToIso(tomorrow, '11:00', ZONE), kind: 'BUSY', auto: false },
      { id: 'b2', title: 'Write report', startAt: zonedToIso(tomorrow, '11:00', ZONE), endAt: zonedToIso(tomorrow, '12:30', ZONE), kind: 'PLAN', auto: true, taskId: 't1' },
    ])
  })

  afterEach(() => mock.restore())

  it('lists the week’s blocks by local day', async () => {
    renderAsUser(<SchedulePage />, '/page', ZONE)
    const lecture = (await screen.findByText('Lecture')).closest('li')!
    expect(lecture).toHaveTextContent('Busy')
    const report = screen.getByText('Write report').closest('li')!
    expect(report).toHaveTextContent('Planned, by the scheduler')
    expect(screen.getByText('1h 30m of 4h planned')).toBeInTheDocument()
    expect(screen.getAllByText('Free').length).toBe(6)
  })

  it('leaves imported meetings to the calendar they came from', async () => {
    mock.onGet('/time-blocks').reply(200, [
      { id: 'b9', title: 'Stand-up', startAt: zonedToIso(tomorrow, '10:00', ZONE), endAt: zonedToIso(tomorrow, '10:15', ZONE), kind: 'BUSY', auto: false, calendarId: 'c1' },
    ])
    renderAsUser(<SchedulePage />, '/page', ZONE)
    expect((await screen.findByText('Stand-up')).closest('li')).toHaveTextContent('Busy, from your calendar')
    expect(screen.queryByRole('button', { name: /^Remove Stand-up/ })).not.toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Connect a calendar' })).toHaveAttribute('href', '/connections#calendars')
  })

  it('previews a plan and applies it', async () => {
    const result = {
      from: today, to: addDays(today, 6), applied: false, removedBlocks: 0, dailyFocusLimitMinutes: 240,
      blocks: [{ taskId: 't2', title: 'Read paper', startAt: zonedToIso(tomorrow, '09:00', ZONE), endAt: zonedToIso(tomorrow, '09:45', ZONE) }],
      unplaced: [{ taskId: 't3', title: 'Thesis', minutesLeft: 120 }],
      lateTaskIds: ['t2'],
    }
    mock.onPost('/schedule/auto').reply((config) => [200, { ...result, applied: !JSON.parse(config.data).dryRun }])
    renderAsUser(<SchedulePage />, '/page', ZONE)
    fireEvent.click(await screen.findByRole('button', { name: 'Plan my week' }))

    const preview = await screen.findByRole('region', { name: 'Here’s the plan' })
    expect(within(preview).getByText(/Read paper$/, { selector: 'li' })).toBeInTheDocument()
    expect(within(preview).getByText(/Thesis \(2h left\)/)).toBeInTheDocument()
    expect(within(preview).getByText('Planned after the deadline: Read paper.')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ days: 7, dryRun: true })

    fireEvent.click(within(preview).getByRole('button', { name: 'Apply plan' }))
    expect(await screen.findByText('Planned 1 block of focus time.')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[1].data)).toEqual({ days: 7, dryRun: false })
    expect(screen.queryByRole('region', { name: 'Here’s the plan' })).not.toBeInTheDocument()
  })

  it('adds busy time in the user’s time zone', async () => {
    mock.onPost('/time-blocks').reply((config) => [201, { id: 'b3', auto: false, ...JSON.parse(config.data) }])
    renderAsUser(<SchedulePage />, '/page', ZONE)
    fireEvent.click(await screen.findByRole('button', { name: 'Add busy time' }))
    const dialog = screen.getByRole('dialog', { name: 'Add busy time' })
    fireEvent.change(within(dialog).getByLabelText('What is it?'), { target: { value: 'Gym' } })
    fireEvent.change(within(dialog).getByLabelText('Day'), { target: { value: tomorrow } })
    fireEvent.change(within(dialog).getByLabelText('From'), { target: { value: '07:00' } })
    fireEvent.change(within(dialog).getByLabelText('To'), { target: { value: '08:00' } })
    fireEvent.click(within(dialog).getByRole('button', { name: 'Add busy time' }))

    expect(await screen.findByText('Gym')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({
      title: 'Gym', kind: 'BUSY', startAt: zonedToIso(tomorrow, '07:00', ZONE), endAt: zonedToIso(tomorrow, '08:00', ZONE),
    })
    expect(JSON.parse(mock.history.post[0].data).startAt).toBe(`${tomorrow}T01:30:00.000Z`)
  })

  it('saves the scheduler settings', async () => {
    mock.onPut('/planner-settings').reply((config) => [200, JSON.parse(config.data)])
    renderAsUser(<SchedulePage />, '/page', ZONE)
    fireEvent.change(await screen.findByLabelText('Focus per day, at most'), { target: { value: '180' } })
    fireEvent.change(screen.getByLabelText('Day starts'), { target: { value: '08:00' } })
    fireEvent.click(screen.getByRole('button', { name: 'Save' }))
    expect(await screen.findByText(/Saved/)).toBeInTheDocument()
    expect(JSON.parse(mock.history.put[0].data)).toEqual({
      dailyFocusLimitMinutes: 180, workStart: '08:00', workEnd: '18:00', weeklyReview: false,
    })
  })
})
