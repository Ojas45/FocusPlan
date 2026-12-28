import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { Link } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '../../api/client'
import { renderAsUser } from '../../test/renderApp'
import { CalendarConnection } from './CalendarConnection'

const WORK = { id: 'c1', name: 'Work', upcoming: 3, lastSyncedAt: '2026-12-28T09:00:00Z' }

describe('CalendarConnection', () => {
  let mock: MockAdapter
  beforeEach(() => {
    mock = new MockAdapter(api)
  })
  afterEach(() => mock.restore())

  it('adds, updates and removes a calendar', async () => {
    mock.onGet('/calendars').reply(200, { feedOn: false, imports: [] })
    mock.onPost('/calendars/imports').reply(201, WORK)
    mock.onPost('/calendars/imports/c1/sync').reply(200, { ...WORK, lastError: 'Couldn’t reach the calendar.' })
    mock.onDelete('/calendars/imports/c1').reply(204)
    renderAsUser(<CalendarConnection />)

    await userEvent.type(await screen.findByLabelText('Private calendar link'), 'https://calendar.google.com/x.ics')
    await userEvent.click(screen.getByRole('button', { name: 'Add calendar' }))
    expect(await screen.findByText(/3 meetings coming up/)).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ url: 'https://calendar.google.com/x.ics' })
    expect(screen.getByLabelText('Private calendar link')).toHaveValue('')

    await userEvent.click(screen.getByRole('button', { name: 'Update Work now' }))
    expect(await screen.findByText('Couldn’t reach the calendar.')).toBeInTheDocument()
    await waitFor(() => expect(screen.getByRole('button', { name: 'Remove Work' })).toBeEnabled())
    await userEvent.click(screen.getByRole('button', { name: 'Remove Work' }))
    await waitFor(() => expect(screen.queryByText('Work')).not.toBeInTheDocument())
  })

  it('scrolls into view when linked to', async () => {
    const scroll = vi.fn()
    Element.prototype.scrollIntoView = scroll
    mock.onGet('/calendars').reply(200, { feedOn: false, imports: [] })
    renderAsUser(
      <>
        <Link to="#calendars">Jump</Link>
        <CalendarConnection />
      </>,
    )
    await userEvent.click(screen.getByRole('link', { name: 'Jump' }))
    await screen.findByLabelText('Private calendar link')
    await waitFor(() => expect(scroll).toHaveBeenCalledTimes(1))
  })

  it('says why a link was refused and keeps it to correct', async () => {
    mock.onGet('/calendars').reply(200, { feedOn: false, imports: [] })
    mock.onPost('/calendars/imports').reply(400, { status: 400, detail: 'Use a private calendar link' })
    renderAsUser(<CalendarConnection />)
    await userEvent.type(await screen.findByLabelText('Private calendar link'), 'https://example.com')
    await userEvent.click(screen.getByRole('button', { name: 'Add calendar' }))
    expect(await screen.findByText('Use a private calendar link')).toBeInTheDocument()
    expect(screen.getByLabelText('Private calendar link')).toHaveValue('https://example.com')
  })

  it('creates the private link, then turns it off', async () => {
    mock.onGet('/calendars').reply(200, { feedOn: false, imports: [] })
    mock.onPost('/calendars/feed').reply(200, { path: '/api/v1/calendars/feed/abc.ics' })
    mock.onDelete('/calendars/feed').reply(204)
    renderAsUser(<CalendarConnection />)
    await userEvent.click(await screen.findByRole('button', { name: 'Create private link' }))
    const url = `${window.location.origin}/api/v1/calendars/feed/abc.ics`
    expect(await screen.findByLabelText('Your private link')).toHaveValue(url)
    expect(screen.getByRole('link', { name: 'Open in Apple Calendar' })).toHaveAttribute(
      'href',
      url.replace(/^https?:/, 'webcal:'),
    )
    await userEvent.click(screen.getByRole('button', { name: 'Turn off link' }))
    expect(await screen.findByRole('button', { name: 'Create private link' })).toBeInTheDocument()
    expect(screen.queryByLabelText('Your private link')).not.toBeInTheDocument()
  })
})
