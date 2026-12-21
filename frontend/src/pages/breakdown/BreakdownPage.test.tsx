import { fireEvent, screen } from '@testing-library/react'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it } from 'vitest'
import { api } from '../../api/client'
import { addDays, todayIn } from '../../lib/dates'
import { renderAsUser } from '../../test/renderApp'
import { BreakdownPage } from './BreakdownPage'

const today = todayIn('UTC')

describe('BreakdownPage', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onGet('/goals').reply(200, [{ id: 'g1', title: 'Statistics', color: 'sage', archived: false, createdAt: '' }])
    mock.onGet('/ai/status').reply(200, { available: true, provider: 'Groq', requestsLeftToday: 9, chatMessagesLeftToday: 40, estimateRatio: 1.5, estimateSamples: 8 })
    mock.onPost('/ai/breakdown').reply(200, {
      goal: 'Pass the exam',
      deadline: addDays(today, 7),
      goalId: 'g1',
      estimateRatio: 1.5,
      aiRequestsLeftToday: 8,
      tasks: [
        { title: 'Review chapters 1-3', estimatedMinutes: 60, adjustedMinutes: 90, priority: 'HIGH', suggestedDate: today },
        { title: 'Do a past paper', estimatedMinutes: 120, adjustedMinutes: 180, priority: 'MEDIUM', suggestedDate: addDays(today, 3) },
      ],
    })
  })

  afterEach(() => mock.restore())

  it('proposes tasks, lets the user edit them, and saves only what they keep', async () => {
    renderAsUser(<BreakdownPage />)
    const goalInput = await screen.findByLabelText('What do you want to get done?')
    expect(await screen.findByText(/9 of today’s AI requests left/)).toBeInTheDocument()
    await screen.findByRole('option', { name: 'Statistics' })
    fireEvent.change(screen.getByLabelText('Goal'), { target: { value: 'g1' } })
    expect(goalInput).toHaveValue('Statistics')
    expect(screen.getByText(/sent to Groq to suggest tasks/)).toBeInTheDocument()

    fireEvent.change(goalInput, { target: { value: 'Pass the exam' } })
    fireEvent.click(screen.getByRole('button', { name: 'Suggest tasks' }))

    expect(await screen.findByDisplayValue('Review chapters 1-3')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[0].data)).toMatchObject({ goal: 'Pass the exam', goalId: 'g1' })
    expect(screen.getByText(/usually take 1.5× your estimates/)).toBeInTheDocument()
    expect(screen.getByLabelText('Task 1 minutes')).toHaveValue('90')
    expect(screen.getByText('AI: 1h')).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('Task 1 name'), { target: { value: 'Review chapters 1-4' } })
    fireEvent.change(screen.getByLabelText('Task 1 priority'), { target: { value: 'LOW' } })
    fireEvent.click(screen.getByLabelText('Keep task 2'))
    expect(screen.getByText(/1 task, 1h 30m/)).toBeInTheDocument()

    mock.onPost('/ai/breakdown/confirm').reply(201, { tasks: [{ id: 't1' }] })
    fireEvent.click(screen.getByRole('button', { name: 'Add 1 task' }))

    expect(await screen.findByText('Added 1 task')).toBeInTheDocument()
    expect(JSON.parse(mock.history.post[1].data)).toEqual({
      goalId: 'g1',
      deadline: addDays(today, 7),
      tasks: [{ title: 'Review chapters 1-4', estimatedMinutes: 90, priority: 'LOW', plannedDate: today }],
    })
    expect(screen.getByRole('link', { name: 'Plan them into my week' })).toHaveAttribute('href', '/schedule')
  })

  it('checks minutes before saving', async () => {
    renderAsUser(<BreakdownPage />)
    fireEvent.change(await screen.findByLabelText('What do you want to get done?'), { target: { value: 'Pass the exam' } })
    fireEvent.click(screen.getByRole('button', { name: 'Suggest tasks' }))
    fireEvent.change(await screen.findByLabelText('Task 2 minutes'), { target: { value: 'lots' } })
    fireEvent.click(screen.getByRole('button', { name: 'Add 2 tasks' }))
    expect(await screen.findByText(/“Do a past paper”: enter minutes/)).toBeInTheDocument()
    expect(mock.history.post).toHaveLength(1)
  })

  it('shows the server’s error, such as the daily limit', async () => {
    mock.onPost('/ai/breakdown').reply(429, { detail: 'You’ve used today’s 10 AI requests. They reset at midnight.' })
    renderAsUser(<BreakdownPage />)
    fireEvent.change(await screen.findByLabelText('What do you want to get done?'), { target: { value: 'Pass the exam' } })
    fireEvent.click(screen.getByRole('button', { name: 'Suggest tasks' }))
    expect(await screen.findByText(/used today’s 10 AI requests/)).toBeInTheDocument()
  })

  it('says so when AI isn’t set up', async () => {
    mock.onGet('/ai/status').reply(200, { available: false, provider: 'the AI provider', requestsLeftToday: 0, chatMessagesLeftToday: 40, estimateRatio: 1, estimateSamples: 0 })
    renderAsUser(<BreakdownPage />)
    expect(await screen.findByText('AI planning isn’t set up on this server yet.')).toBeInTheDocument()
    expect(screen.getByRole('button', { name: 'Suggest tasks' })).toBeDisabled()
  })
})
