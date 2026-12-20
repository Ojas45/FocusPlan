import { screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import { renderAsUser } from '../../test/renderApp'
import { RoomsPage } from './RoomsPage'

describe('RoomsPage', () => {
  let mock: MockAdapter
  beforeEach(() => {
    mock = new MockAdapter(api)
  })
  afterEach(() => mock.restore())

  it('lists your rooms', async () => {
    mock.onGet('/rooms').reply(200, [
      { id: 'r1', name: 'Exam prep', owner: true, memberCount: 3 },
      { id: 'r2', name: 'Solo', owner: false, memberCount: 1 },
    ])
    renderAsUser(<RoomsPage />)
    const link = await screen.findByRole('link', { name: /Exam prep/ })
    expect(link).toHaveAttribute('href', '/rooms/r1')
    expect(link).toHaveTextContent('3 people')
    expect(link).toHaveTextContent('Owner')
    expect(screen.getByRole('link', { name: /Solo/ })).toHaveTextContent('Just you')
  })

  it('creates a room and opens it', async () => {
    mock.onGet('/rooms').reply(200, [])
    mock.onPost('/rooms').reply(201, { id: 'r9', name: 'Thesis' })
    renderAsUser(<RoomsPage />)
    expect(await screen.findByText(/not in any rooms yet/)).toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Create room' }))
    expect(screen.getByText('Give the room a name.')).toBeInTheDocument()
    await userEvent.type(screen.getByLabelText('Room name'), 'Thesis')
    await userEvent.click(screen.getByRole('button', { name: 'Create room' }))
    expect(await screen.findByText('Elsewhere')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ name: 'Thesis' })
  })

  it('shows why a code did not work', async () => {
    mock.onGet('/rooms').reply(200, [])
    mock.onPost('/rooms/join').reply(404, { status: 404, detail: 'No room has that invite code' })
    renderAsUser(<RoomsPage />)
    await userEvent.type(await screen.findByLabelText('Invite code'), 'abcd-efgh')
    await userEvent.click(screen.getByRole('button', { name: 'Join room' }))
    expect(await screen.findByText('No room has that invite code')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toEqual({
      inviteCode: 'abcd-efgh',
    })
  })
})
