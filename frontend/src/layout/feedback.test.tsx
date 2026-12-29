import { screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../api/client'
import { FeedbackPage } from '../pages/feedback/FeedbackPage'
import { renderAsUser } from '../test/renderApp'
import { AppShell } from './AppShell'

const owner = { id: 'u1', email: 'ada@example.com', timezone: 'UTC', createdAt: '', owner: true }

describe('feedback', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
  })

  afterEach(() => mock.restore())

  it('sends a message with only the section of the page, never an invite code', async () => {
    mock.onPost('/feedback').reply(204)
    renderAsUser(<AppShell />, '/rooms/join/ABCD-EFGH')
    await userEvent.click(screen.getByRole('button', { name: 'Send feedback' }))
    const dialog = within(screen.getByRole('dialog'))
    await userEvent.click(dialog.getByLabelText('A problem'))
    await userEvent.type(dialog.getByLabelText('Your message'), 'The code didn’t work')
    await userEvent.click(dialog.getByRole('button', { name: 'Send feedback' }))
    expect(await screen.findByText(/Your feedback was sent/)).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ kind: 'PROBLEM', message: 'The code didn’t work', page: '/rooms' })
  })

  it('asks for a message, and keeps what was written when sending fails', async () => {
    mock.onPost('/feedback').networkError()
    renderAsUser(<AppShell />)
    await userEvent.click(screen.getByRole('button', { name: 'Send feedback' }))
    const dialog = within(screen.getByRole('dialog'))
    await userEvent.click(dialog.getByRole('button', { name: 'Send feedback' }))
    expect(dialog.getByRole('alert')).toHaveTextContent('Write a few words first.')
    expect(mock.history.post).toHaveLength(0)
    await userEvent.type(dialog.getByLabelText('Your message'), 'Hello')
    await userEvent.click(dialog.getByRole('button', { name: 'Send feedback' }))
    expect(await dialog.findByText(/Can't reach FocusPlan/)).toBeInTheDocument()
    expect(dialog.getByLabelText('Your message')).toHaveValue('Hello')
  })

  it('shows the inbox to the owner only', async () => {
    mock.onGet('/feedback').reply(200, [
      { id: 'f1', kind: 'IDEA', message: 'Add a widget', page: '/focus', email: 'bob@example.com', createdAt: '2026-12-28T10:00:00Z' },
    ])
    const { unmount } = renderAsUser(<FeedbackPage />, '/page', 'UTC', { user: owner })
    expect(await screen.findByText('Add a widget')).toBeInTheDocument()
    expect(screen.getByText('from Focus')).toBeInTheDocument()
    unmount()
    mock.resetHistory()
    renderAsUser(<FeedbackPage />)
    expect(screen.queryByRole('heading', { name: 'Feedback' })).not.toBeInTheDocument()
    expect(mock.history.get).toHaveLength(0)
  })

  it('links to the inbox only for the owner', () => {
    const { unmount } = renderAsUser(<AppShell />, '/page', 'UTC', { user: owner })
    expect(screen.getByRole('link', { name: 'Feedback inbox' })).toHaveAttribute('href', '/feedback')
    unmount()
    renderAsUser(<AppShell />)
    expect(screen.queryByRole('link', { name: 'Feedback inbox' })).not.toBeInTheDocument()
  })
})
