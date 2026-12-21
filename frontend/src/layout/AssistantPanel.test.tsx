import { fireEvent, screen, waitFor, within } from '@testing-library/react'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '../api/client'
import type { ChatMessage } from '../api/chat'
import { renderAsUser } from '../test/renderApp'
import { AssistantPanel } from './AssistantPanel'

const STATUS = { available: true, provider: 'Groq', requestsLeftToday: 10, chatMessagesLeftToday: 40, estimateRatio: 1, estimateSamples: 0 }

const reply: ChatMessage = {
  id: 'm2',
  role: 'ASSISTANT',
  content: 'Tomorrow is busy.\n- Move the lab report to Wednesday',
  actions: [
    { type: 'UPDATE_TASK', summary: '“Submit lab report”: move to Wed 23 Dec', status: 'PROPOSED', taskId: 't1' },
    { type: 'PLAN_WEEK', summary: 'Plan the next 7 days with the scheduler', status: 'PROPOSED' },
  ],
  createdAt: '2026-12-21T10:00:00Z',
}

describe('AssistantPanel', () => {
  let mock: MockAdapter

  beforeEach(() => {
    mock = new MockAdapter(api)
    mock.onGet('/ai/status').reply(200, STATUS)
    mock.onGet('/ai/chats').reply(200, [])
  })

  afterEach(() => mock.restore())

  it('sends a message, shows suggestions and applies one only when asked', async () => {
    mock.onPost('/ai/chat').reply(200, {
      chat: { id: 'c1', title: 'Is tomorrow too full?', updatedAt: '2026-12-21T10:00:00Z' },
      message: { id: 'm1', role: 'USER', content: 'Is tomorrow too full?', actions: [], createdAt: '2026-12-21T10:00:00Z' },
      reply,
      messagesLeftToday: 39,
    })
    mock.onPost('/ai/chats/c1/messages/m2/actions/0/apply').reply(200, {
      ...reply,
      actions: [{ ...reply.actions[0], status: 'APPLIED' }, reply.actions[1]],
    })
    const changed = vi.fn()
    window.addEventListener('focusplan:data-changed', changed)

    renderAsUser(<AssistantPanel open onClose={() => {}} />)
    expect(await screen.findByText(/are sent to Groq\. 40 messages left today\./)).toBeInTheDocument()
    expect(screen.getByText(/not notes/)).toBeInTheDocument()

    fireEvent.change(screen.getByLabelText('Message'), { target: { value: 'Is tomorrow too full?' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))

    expect(await screen.findByText(/Tomorrow is busy\./)).toBeInTheDocument()
    expect(screen.getByText('Move the lab report to Wednesday').tagName).toBe('LI')
    expect(JSON.parse(mock.history.post[0].data)).toEqual({ message: 'Is tomorrow too full?', chatId: null })
    expect(screen.getByText(/39 messages left today/)).toBeInTheDocument()
    expect(screen.getByRole('option', { name: 'Is tomorrow too full?' })).toBeInTheDocument()
    expect(mock.history.post).toHaveLength(1)
    expect(changed).not.toHaveBeenCalled()

    const card = screen.getByText('“Submit lab report”: move to Wed 23 Dec').closest('li')!
    fireEvent.click(within(card).getByRole('button', { name: 'Apply' }))

    expect(await within(card).findByText('Applied')).toBeInTheDocument()
    expect(changed).toHaveBeenCalledTimes(1)
    expect(screen.getByRole('button', { name: 'Dismiss' })).toBeInTheDocument()
    window.removeEventListener('focusplan:data-changed', changed)
  })

  it('keeps the message when sending fails', async () => {
    mock.onPost('/ai/chat').reply(502, { detail: 'The AI service didn’t answer. Try again in a moment.' })
    renderAsUser(<AssistantPanel open onClose={() => {}} />)
    await screen.findByText(/40 messages left today/)

    fireEvent.change(screen.getByLabelText('Message'), { target: { value: 'Plan my week' } })
    fireEvent.keyDown(screen.getByLabelText('Message'), { key: 'Enter' })

    expect(await screen.findByRole('alert')).toHaveTextContent('The AI service didn’t answer')
    expect(screen.getByLabelText('Message')).toHaveValue('Plan my week')
  })

  it('opens a saved chat and deletes it', async () => {
    mock.onGet('/ai/chats').reply(200, [{ id: 'c1', title: 'Thesis plan', updatedAt: '2026-12-20T10:00:00Z' }])
    mock.onGet('/ai/chats/c1').reply(200, {
      id: 'c1', title: 'Thesis plan', updatedAt: '2026-12-20T10:00:00Z',
      messages: [{ ...reply, actions: [{ ...reply.actions[1], status: 'APPLIED', result: 'Planned 4 blocks.' }] }],
    })
    mock.onDelete('/ai/chats/c1').reply(204)
    renderAsUser(<AssistantPanel open onClose={() => {}} />)

    fireEvent.change(await screen.findByLabelText('Chat'), { target: { value: 'c1' } })
    expect(await screen.findByText(/Applied · Planned 4 blocks\./)).toBeInTheDocument()

    fireEvent.click(screen.getByRole('button', { name: 'Delete' }))
    await waitFor(() => expect(screen.queryByRole('option', { name: 'Thesis plan' })).not.toBeInTheDocument())
    expect(screen.getByText(/Nothing changes until you press Apply/)).toBeInTheDocument()
  })

  it('says when the assistant isn’t set up', async () => {
    mock.onGet('/ai/status').reply(200, { ...STATUS, available: false })
    renderAsUser(<AssistantPanel open onClose={() => {}} />)
    expect(await screen.findByText(/isn’t set up on this server yet/)).toBeInTheDocument()
    expect(screen.getByLabelText('Message')).toBeDisabled()
  })
})
