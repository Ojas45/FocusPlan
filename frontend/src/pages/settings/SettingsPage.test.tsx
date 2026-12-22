import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { AxiosError, AxiosHeaders } from 'axios'
import { describe, expect, it, vi } from 'vitest'
import { renderAsUser } from '../../test/renderApp'
import { SettingsPage } from './SettingsPage'

function wrongPassword() {
  const headers = new AxiosHeaders()
  return new AxiosError('Bad Request', '400', { headers }, null, {
    status: 400,
    statusText: 'Bad Request',
    headers: {},
    config: { headers },
    data: { status: 400, detail: "That password isn't right" },
  })
}

describe('SettingsPage', () => {
  it('shows the account details', () => {
    renderAsUser(<SettingsPage />, '/page', 'Asia/Kolkata')
    expect(screen.getByText('ada@example.com')).toBeInTheDocument()
    expect(screen.getByText('Asia/Kolkata')).toBeInTheDocument()
    expect(screen.getByRole('link', { name: 'Read the privacy policy' })).toHaveAttribute('href', '/privacy')
  })

  it('asks for the password before deleting, and shows a wrong password', async () => {
    const deleteAccount = vi.fn().mockRejectedValueOnce(wrongPassword()).mockResolvedValueOnce(undefined)
    renderAsUser(<SettingsPage />, '/page', 'UTC', { deleteAccount })

    await userEvent.click(screen.getByRole('button', { name: 'Delete account' }))
    const dialog = screen.getByRole('dialog', { name: 'Delete your account?' })
    expect(dialog).toHaveTextContent('ada@example.com')

    await userEvent.click(screen.getByRole('button', { name: 'Delete forever' }))
    expect(screen.getByText('Enter your password to confirm.')).toBeInTheDocument()
    expect(deleteAccount).not.toHaveBeenCalled()

    await userEvent.type(screen.getByLabelText('Password'), 'not it')
    await userEvent.click(screen.getByRole('button', { name: 'Delete forever' }))
    expect(await screen.findByText("That password isn't right")).toBeInTheDocument()

    await userEvent.clear(screen.getByLabelText('Password'))
    await userEvent.type(screen.getByLabelText('Password'), 'the right one')
    await userEvent.click(screen.getByRole('button', { name: 'Delete forever' }))
    expect(deleteAccount).toHaveBeenLastCalledWith({ password: 'the right one' })
  })

  it('can be cancelled', async () => {
    const deleteAccount = vi.fn()
    renderAsUser(<SettingsPage />, '/page', 'UTC', { deleteAccount })
    await userEvent.click(screen.getByRole('button', { name: 'Delete account' }))
    await userEvent.click(screen.getByRole('button', { name: 'Keep my account' }))
    expect(screen.queryByRole('dialog')).not.toBeInTheDocument()
    expect(deleteAccount).not.toHaveBeenCalled()
  })
})
