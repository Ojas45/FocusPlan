import { screen, waitFor } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import { renderAsUser } from '../../test/renderApp'
import { TelegramConnection } from './TelegramConnection'

const LINKED = { available: true, botUsername: 'TestPlanBot', linked: true, reminders: true, reminderTime: '21:00' }

describe('TelegramConnection', () => {
  let mock: MockAdapter
  beforeEach(() => {
    mock = new MockAdapter(api)
  })
  afterEach(() => mock.restore())

  it('says so when the server has no bot', async () => {
    mock.onGet('/telegram').reply(200, { available: false, linked: false })
    renderAsUser(<TelegramConnection />)
    expect(await screen.findByText(/The bot isn’t available right now/)).toBeInTheDocument()
    expect(screen.queryByRole('button')).not.toBeInTheDocument()
  })

  it('connects through a one-time link and notices when it is done', async () => {
    mock.onGet('/telegram').replyOnce(200, { available: true, botUsername: 'TestPlanBot', linked: false })
    mock.onPost('/telegram/link').reply(200, { url: 'https://t.me/TestPlanBot?start=link_x', expiresAt: '' })
    renderAsUser(<TelegramConnection />)
    await userEvent.click(await screen.findByRole('button', { name: 'Connect Telegram' }))
    expect(await screen.findByRole('link', { name: 'Open Telegram' })).toHaveAttribute(
      'href',
      'https://t.me/TestPlanBot?start=link_x',
    )
    mock.onGet('/telegram').reply(200, LINKED)
    expect(await screen.findByText(/Connected to @TestPlanBot/, {}, { timeout: 4500 })).toBeInTheDocument()
  })

  it('changes the check-in and disconnects', async () => {
    mock.onGet('/telegram').reply(200, LINKED)
    mock.onPut('/telegram/settings').reply((config) => [200, { ...LINKED, ...JSON.parse(config.data) }])
    mock.onDelete('/telegram/link').reply(204)
    renderAsUser(<TelegramConnection />)
    await userEvent.selectOptions(await screen.findByLabelText('Check-in time'), '19:30')
    await waitFor(() => expect(screen.getByLabelText('Check-in time')).toHaveValue('19:30'))
    await waitFor(() => expect(screen.getByRole('checkbox')).toBeEnabled())
    await userEvent.click(screen.getByRole('checkbox', { name: 'Check in with me every evening' }))
    await waitFor(() => expect(screen.getByLabelText('Check-in time')).toBeDisabled())
    expect(JSON.parse(mock.history.put[1].data)).toEqual({ reminders: false, reminderTime: '19:30' })
    await waitFor(() => expect(screen.getByRole('button', { name: 'Disconnect Telegram' })).toBeEnabled())
    await userEvent.click(screen.getByRole('button', { name: 'Disconnect Telegram' }))
    expect(await screen.findByRole('button', { name: 'Connect Telegram' })).toBeInTheDocument()
  })

  it('shows why a link could not be made', async () => {
    mock.onGet('/telegram').reply(200, { available: true, linked: false })
    mock.onPost('/telegram/link').reply(503, { status: 503, detail: "The Telegram bot isn't available right now" })
    renderAsUser(<TelegramConnection />)
    await userEvent.click(await screen.findByRole('button', { name: 'Connect Telegram' }))
    expect(await screen.findByText("The Telegram bot isn't available right now")).toBeInTheDocument()
  })
})
