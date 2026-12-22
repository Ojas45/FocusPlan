import { act, render, screen, within } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import MockAdapter from 'axios-mock-adapter'
import { MemoryRouter, Route, Routes } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '../../api/client'
import type { RoomDetail, RoomTimer } from '../../api/rooms'
import { AuthContext, type AuthContextValue } from '../../auth/authContext'
import type { RoomEvent } from '../../rooms/roomSocket'
import { ThemeProvider } from '../../theme/ThemeProvider'
import { RoomPage } from './RoomPage'

// The live connection is replaced by one the test drives.
const socket = vi.hoisted(() => ({
  emit: (() => {}) as (event: RoomEvent) => void,
  connected: 0,
}))
vi.mock('../../rooms/roomSocket', () => ({
  connectRoom: (
    _roomId: string,
    handlers: {
      onEvent: (e: RoomEvent) => void
      onConnection: (c: string) => void
    },
  ) => {
    socket.emit = handlers.onEvent
    socket.connected++
    handlers.onConnection('live')
    return () => {}
  },
}))

const ME = 'u-ada'

function room(overrides: Partial<RoomDetail> = {}): RoomDetail {
  return {
    id: 'r1',
    name: 'Exam prep',
    inviteCode: 'ABCDEFGH',
    ownerId: ME,
    timezone: 'Asia/Kolkata',
    serverTime: '2027-03-01T09:00:00Z',
    members: [
      { userId: ME, name: 'ada', owner: true, online: true, presence: null },
      {
        userId: 'u-bob',
        name: 'bob',
        owner: false,
        online: true,
        presence: {
          status: 'FOCUSING',
          taskTitle: 'Read chapter 3',
          plannedMinutes: 50,
          remainingSeconds: 1500,
          focusedSeconds: 1500,
          serverTime: '',
        },
      },
      {
        userId: 'u-cy',
        name: 'cy',
        owner: false,
        online: false,
        presence: null,
      },
    ],
    timer: null,
    leaderboard: {
      weekStart: '2027-03-01',
      entries: [
        { userId: 'u-bob', name: 'bob', focusMinutes: 130 },
        { userId: ME, name: 'ada', focusMinutes: 65 },
        { userId: 'u-cy', name: 'cy', focusMinutes: 0 },
      ],
    },
    ...overrides,
  }
}

function renderRoom(userId = ME) {
  const auth: AuthContextValue = {
    status: 'authenticated',
    user: {
      id: userId,
      email: 'ada@example.com',
      timezone: 'Asia/Kolkata',
      createdAt: '',
    },
    notice: null,
    login: async () => {},
    signup: async () => {},
    pendingConfirmation: null,
    checkConfirmation: async () => false,
    resendConfirmation: async () => {},
    loginWithGoogle: async () => {},
    sendPasswordReset: async () => {},
    logout: async () => {},
    deleteAccount: async () => {},
  }
  return render(
    <ThemeProvider>
      <AuthContext.Provider value={auth}>
        <MemoryRouter initialEntries={['/rooms/r1']}>
          <Routes>
            <Route path="/rooms/:roomId" element={<RoomPage />} />
            <Route path="/rooms" element={<p>Rooms list</p>} />
          </Routes>
        </MemoryRouter>
      </AuthContext.Provider>
    </ThemeProvider>,
  )
}

describe('RoomPage', () => {
  let mock: MockAdapter
  beforeEach(() => {
    mock = new MockAdapter(api)
  })
  afterEach(() => mock.restore())

  it('shows who is focusing on what, the invite code and the week', async () => {
    mock.onGet('/rooms/r1').reply(200, room())
    renderRoom()
    expect(await screen.findByRole('heading', { name: 'Exam prep' })).toBeInTheDocument()
    expect(screen.getByText('ABCD-EFGH')).toBeInTheDocument()

    const people = within(screen.getByRole('region', { name: 'People' }))
    expect(people.getByText('Focusing on Read chapter 3, 25 min left')).toBeInTheDocument()
    expect(people.getByText('In the room')).toBeInTheDocument()
    expect(people.getByText('Away')).toBeInTheDocument()
    // Whoever is focusing is listed first.
    expect(people.getAllByRole('listitem')[0]).toHaveTextContent('bob')

    const week = within(screen.getByRole('region', { name: 'This week' }))
    const rows = week.getAllByRole('listitem')
    expect(rows[0]).toHaveTextContent('bob')
    expect(rows[0]).toHaveTextContent('2h 10m')
    expect(rows[1]).toHaveTextContent('ada (you)')
    expect(rows).toHaveLength(3)
  })

  it('updates live from room events', async () => {
    mock.onGet('/rooms/r1').reply(200, room())
    renderRoom()
    await screen.findByRole('heading', { name: 'Exam prep' })

    act(() => socket.emit({ type: 'presence', userId: 'u-bob', presence: null }))
    act(() => socket.emit({ type: 'online', userId: 'u-cy', online: true }))
    act(() =>
      socket.emit({
        type: 'presence',
        userId: 'u-cy',
        presence: {
          status: 'PAUSED',
          taskTitle: 'Essay',
          focusedSeconds: 60,
          serverTime: '',
        },
      }),
    )
    const people = within(screen.getByRole('region', { name: 'People' }))
    // Our own stale "offline" never shows while we're connected.
    act(() => socket.emit({ type: 'online', userId: ME, online: false }))
    expect(people.getByText('Paused: Essay')).toBeInTheDocument()
    expect(people.getAllByText('In the room')).toHaveLength(2)

    act(() =>
      socket.emit({
        type: 'leaderboard',
        leaderboard: {
          weekStart: '2027-03-01',
          entries: [{ userId: 'u-cy', name: 'cy', focusMinutes: 300 }],
        },
      }),
    )
    expect(within(screen.getByRole('region', { name: 'This week' })).getByText('5h')).toBeInTheDocument()
  })

  it('lets the owner start the group timer, and shows it to everyone', async () => {
    mock.onGet('/rooms/r1').reply(200, room())
    const timer: RoomTimer = {
      phase: 'FOCUS',
      round: 1,
      rounds: 3,
      focusMinutes: 30,
      breakMinutes: 5,
      phaseStartedAt: '',
      phaseEndsAt: '',
      remainingSeconds: 1800,
      paused: false,
      participants: [ME],
      serverTime: '',
    }
    mock.onPost('/rooms/r1/timer').reply(201, timer)
    renderRoom()
    const focus = await screen.findByLabelText('Focus (min)')
    await userEvent.clear(focus)
    await userEvent.type(focus, '30')
    await userEvent.clear(screen.getByLabelText('Rounds'))
    await userEvent.type(screen.getByLabelText('Rounds'), '3')
    await userEvent.click(screen.getByRole('button', { name: 'Start for everyone' }))

    expect(JSON.parse(mock.history.post[0].data)).toEqual({
      focusMinutes: 30,
      breakMinutes: 5,
      rounds: 3,
    })
    expect(await screen.findByText('30:00')).toBeInTheDocument()
    expect(screen.getByText('Round 1 of 3')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Leave timer' })).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Stop for everyone' })).toBeInTheDocument()

    act(() =>
      socket.emit({
        type: 'timer',
        event: 'break-started',
        timer: { ...timer, phase: 'BREAK', remainingSeconds: 300 },
      }),
    )
    expect(screen.getByRole('heading', { name: 'Break' })).toBeInTheDocument()
    expect(screen.getByText('05:00')).toBeInTheDocument()

    act(() => socket.emit({ type: 'timer', event: 'finished', timer: null }))
    expect(screen.getByRole('button', { name: 'Start for everyone' })).toBeInTheDocument()
  })

  it('members can join a running timer but not start one', async () => {
    const timer: RoomTimer = {
      phase: 'FOCUS',
      round: 2,
      rounds: 4,
      focusMinutes: 25,
      breakMinutes: 5,
      phaseStartedAt: '',
      phaseEndsAt: '',
      remainingSeconds: 600,
      paused: false,
      participants: [ME],
      serverTime: '',
    }
    mock.onGet('/rooms/r1').reply(200, room({ timer }))
    mock.onPost('/rooms/r1/timer/join').reply(200, { ...timer, participants: [ME, 'u-bob'] })
    renderRoom('u-bob')
    await screen.findByText('Round 2 of 4')
    expect(screen.queryByRole('button', { name: 'Stop for everyone' })).not.toBeInTheDocument()
    await userEvent.click(screen.getByRole('button', { name: 'Join timer' }))
    expect(await screen.findByRole('button', { name: 'Leave timer' })).toBeInTheDocument()
    expect(screen.getByText(/2 people in this timer/)).toBeInTheDocument()
  })

  it('reloads when membership changes, and confirms before leaving', async () => {
    mock
      .onGet('/rooms/r1')
      .replyOnce(200, room())
      .onGet('/rooms/r1')
      .reply(200, room({ name: 'Renamed later' }))
    mock.onPost('/rooms/r1/leave').reply(204)
    renderRoom()
    await screen.findByRole('heading', { name: 'Exam prep' })
    act(() => socket.emit({ type: 'members' }))
    expect(await screen.findByRole('heading', { name: 'Renamed later' })).toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Leave' }))
    const dialog = screen.getByRole('dialog')
    expect(dialog).toHaveTextContent('bob will become the owner')
    await userEvent.click(within(dialog).getByRole('button', { name: 'Leave room' }))
    expect(await screen.findByText('Rooms list')).toBeInTheDocument()
  })

  it('says so when the room is gone', async () => {
    mock.onGet('/rooms/r1').reply(404, { status: 404, detail: 'Room not found' })
    renderRoom()
    expect(await screen.findByText(/doesn’t exist any more/)).toBeInTheDocument()
  })

  it('the owner pauses and resumes the timer; everyone sees it frozen', async () => {
    const timer: RoomTimer = {
      phase: 'FOCUS',
      round: 1,
      rounds: 2,
      focusMinutes: 25,
      breakMinutes: 5,
      phaseStartedAt: '',
      phaseEndsAt: '',
      remainingSeconds: 600,
      paused: false,
      participants: [ME],
      serverTime: '',
    }
    mock.onGet('/rooms/r1').reply(200, room({ timer }))
    mock.onPost('/rooms/r1/timer/pause').reply(200, { ...timer, paused: true, remainingSeconds: 599 })
    mock.onPost('/rooms/r1/timer/resume').reply(200, { ...timer, remainingSeconds: 599 })
    renderRoom()
    await userEvent.click(await screen.findByRole('button', { name: 'Pause for everyone' }))

    expect(await screen.findByText('Paused')).toBeInTheDocument()
    expect(screen.getByText('09:59')).toBeInTheDocument()
    expect(screen.getByText(/Paused for everyone/)).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Pause for everyone' })).not.toBeInTheDocument()

    await userEvent.click(screen.getByRole('button', { name: 'Resume' }))
    expect(await screen.findByRole('button', { name: 'Pause for everyone' })).toBeInTheDocument()
    expect(screen.queryByText('Paused')).not.toBeInTheDocument()
  })

  it('members see who paused it and have no pause control', async () => {
    const timer: RoomTimer = {
      phase: 'FOCUS',
      round: 1,
      rounds: 2,
      focusMinutes: 25,
      breakMinutes: 5,
      phaseStartedAt: '',
      phaseEndsAt: '',
      remainingSeconds: 300,
      paused: true,
      participants: [ME, 'u-bob'],
      serverTime: '',
    }
    mock.onGet('/rooms/r1').reply(200, room({ timer }))
    renderRoom('u-bob')
    expect(await screen.findByText(/ada paused the timer, and your focus session with it/)).toBeInTheDocument()
    expect(screen.getByText('05:00')).toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Resume' })).not.toBeInTheDocument()
    expect(screen.queryByRole('button', { name: 'Pause for everyone' })).not.toBeInTheDocument()

    act(() => socket.emit({ type: 'timer', event: 'resumed', timer: { ...timer, paused: false } }))
    expect(screen.queryByText('Paused')).not.toBeInTheDocument()
  })
})
