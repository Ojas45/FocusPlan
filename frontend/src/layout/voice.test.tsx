import { act, fireEvent, screen } from '@testing-library/react'
import MockAdapter from 'axios-mock-adapter'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { api } from '../api/client'
import { VoiceSettings } from '../pages/settings/VoiceSettings'
import { renderAsUser } from '../test/renderApp'
import { speechParts } from '../voice/speech'
import { spokenText } from '../voice/spokenText'
import { tempoVoice } from '../voice/voices'
import { AssistantPanel } from './AssistantPanel'

class FakeRecognition {
  static last: FakeRecognition
  onresult: ((e: unknown) => void) | null = null
  onerror: ((e: unknown) => void) | null = null
  onend: (() => void) | null = null
  start = vi.fn()
  stop = vi.fn(() => this.onend?.())
  abort = vi.fn(() => this.onend?.())
  constructor() {
    FakeRecognition.last = this
  }
  hear(...phrases: string[]) {
    act(() => this.onresult?.({ results: phrases.map((transcript) => [{ transcript }]) }))
  }
}

class FakeUtterance {
  onend: (() => void) | null = null
  onerror: (() => void) | null = null
  volume = 1
  text: string
  constructor(text: string) {
    this.text = text
  }
}

const reply = { id: 'm2', role: 'ASSISTANT', content: 'Two things:\n- Call the bank', actions: [], createdAt: '2026-12-29T10:00:00Z' }

describe('voice', () => {
  let mock: MockAdapter
  let synth: { speak: ReturnType<typeof vi.fn>; cancel: ReturnType<typeof vi.fn>; getVoices: () => unknown[] }
  const spoken = () => synth.speak.mock.calls.map(([u]) => u as FakeUtterance).filter((u) => u.volume > 0)

  beforeEach(() => {
    localStorage.clear()
    synth = { speak: vi.fn(), cancel: vi.fn(), getVoices: () => [] }
    vi.stubGlobal('webkitSpeechRecognition', FakeRecognition)
    vi.stubGlobal('speechSynthesis', synth)
    vi.stubGlobal('SpeechSynthesisUtterance', FakeUtterance)
    mock = new MockAdapter(api)
    mock.onGet('/ai/status').reply(200, { available: true, provider: 'Groq', chatMessagesLeftToday: 40 })
    mock.onGet('/ai/chats').reply(200, [])
    mock.onPost('/ai/chat').reply(200, {
      chat: { id: 'c1', title: 'Hi', updatedAt: '' },
      message: { id: 'm1', role: 'USER', content: 'Hi', actions: [], createdAt: '' },
      reply,
      messagesLeftToday: 39,
    })
  })

  afterEach(() => {
    mock.restore()
    vi.unstubAllGlobals()
    localStorage.clear()
  })

  async function openPanel() {
    const view = renderAsUser(<AssistantPanel open onClose={() => {}} />)
    await screen.findByText(/FocusPlan never gets the recording/)
    return view
  }

  const input = () => screen.getByLabelText('Message')
  const mic = () => screen.getByRole('button', { name: 'Speak your message' })

  it('adds speech after what was typed, and sends only when asked', async () => {
    await openPanel()
    fireEvent.change(input(), { target: { value: 'Hello.' } })
    fireEvent.click(mic())
    expect(mic()).toHaveAttribute('aria-pressed', 'true')
    FakeRecognition.last.hear('move')
    FakeRecognition.last.hear('move the report', ' to Friday')
    expect(input()).toHaveValue('Hello. move the report to Friday')
    fireEvent.click(mic())
    expect(mic()).toHaveAttribute('aria-pressed', 'false')
    expect(input()).toHaveValue('Hello. move the report to Friday')
    expect(mock.history.post).toHaveLength(0)
  })

  it('ignores words that arrive after sending', async () => {
    await openPanel()
    fireEvent.click(mic())
    FakeRecognition.last.hear('Plan my week')
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))
    FakeRecognition.last.hear('Plan my week please')
    await screen.findByText('Call the bank')
    expect(input()).toHaveValue('')
  })

  it('answers a spoken message out loud, and a typed one in text', async () => {
    await openPanel()
    fireEvent.click(mic())
    FakeRecognition.last.hear('Plan my week')
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))
    expect(await screen.findByRole('button', { name: 'Stop reading' })).toBeInTheDocument()
    expect(spoken().map((u) => u.text)).toEqual(['Two things:', 'Call the bank'])

    mock.onPost('/ai/chat').reply(200, {
      chat: { id: 'c1', title: 'Hi', updatedAt: '' },
      message: { id: 'm3', role: 'USER', content: 'Thanks', actions: [], createdAt: '' },
      reply: { ...reply, id: 'm4', content: 'Any time.' },
      messagesLeftToday: 38,
    })
    fireEvent.change(input(), { target: { value: 'Thanks' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))
    await screen.findByText('Any time.')
    expect(spoken()).toHaveLength(2)
  })

  it('switches the microphone off when the panel closes', async () => {
    const view = await openPanel()
    fireEvent.click(mic())
    view.unmount()
    expect(FakeRecognition.last.abort).toHaveBeenCalled()
  })

  it('explains a blocked microphone', async () => {
    await openPanel()
    fireEvent.click(mic())
    act(() => {
      FakeRecognition.last.onerror?.({ error: 'not-allowed' })
      FakeRecognition.last.onend?.()
    })
    expect(screen.getByRole('alert')).toHaveTextContent('The microphone is blocked')
    expect(mic()).toHaveAttribute('aria-pressed', 'false')
  })

  it('reads a reply on request, and stops', async () => {
    await openPanel()
    fireEvent.change(input(), { target: { value: 'Hi' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))
    fireEvent.click(await screen.findByRole('button', { name: 'Read aloud' }))
    expect(spoken().map((u) => u.text)).toEqual(['Two things:', 'Call the bank'])
    fireEvent.click(screen.getByRole('button', { name: 'Stop reading' }))
    expect(synth.cancel).toHaveBeenCalled()
    fireEvent.click(screen.getByRole('button', { name: 'Read aloud' }))
    act(() => spoken().at(-1)!.onend?.())
    expect(screen.queryByRole('alert')).not.toBeInTheDocument()
    fireEvent.click(screen.getByRole('button', { name: 'Read aloud' }))
    act(() => spoken().at(-1)!.onerror?.())
    expect(screen.getByRole('button', { name: 'Read aloud' })).toBeInTheDocument()
    expect(screen.getByRole('alert')).toHaveTextContent('couldn’t read that aloud')
  })

  it('reads new replies by itself once switched on in Settings', async () => {
    const settings = renderAsUser(<VoiceSettings />)
    fireEvent.click(screen.getByLabelText('Read every reply aloud'))
    settings.unmount()
    await openPanel()
    fireEvent.change(input(), { target: { value: 'Hi' } })
    fireEvent.click(screen.getByRole('button', { name: 'Send' }))
    expect(await screen.findByRole('button', { name: 'Stop reading' })).toBeInTheDocument()
    expect(spoken()).toHaveLength(2)
  })

  it('hides what the browser can’t do', async () => {
    vi.unstubAllGlobals()
    renderAsUser(<AssistantPanel open onClose={() => {}} />)
    expect(await screen.findByText(/40 messages left today/)).not.toHaveTextContent('microphone')
    expect(screen.queryByRole('button', { name: 'Speak your message' })).not.toBeInTheDocument()
  })

  it.each([
    ['Draft the proposal (1h 30m)', 'Draft the proposal (1 hour 30 minutes)'],
    ['1h30m, 2h, 1m, 45 min and 1.5h', '1 hour 30 minutes, 2 hours, 1 minute, 45 minutes and 1.5 hours'],
    ['FocusPlan: 09:30–11:00 on Wed 23 Dec', 'Focus Plan: 09:30 to 11:00 on Wednesday 23 December'],
    ['Read 3 more pages, 2 hours 15 minutes', 'Read 3 more pages, 2 hours 15 minutes'],
    ['Sat with Mum in March, 5 months ago', 'Sat with Mum in March, 5 months ago'],
  ])('says %s properly', (written, said) => {
    expect(spokenText(written)).toBe(said)
  })

  it('uses the best voice on the device, and an online one only when it is picked', () => {
    const voice = (name: string, more = {}) => ({ name, voiceURI: name, lang: 'en-US', localService: true, default: false, ...more })
    synth.getVoices = () => [
      voice('Zarvox'),
      voice('Rishi', { default: true, lang: 'en-IN' }),
      voice('Google US English', { localService: false }),
      voice('Samantha'),
      voice('Amélie (Premium)', { lang: 'fr-CA' }),
    ]
    expect(tempoVoice()?.name).toBe('Samantha')
    renderAsUser(<VoiceSettings />)
    expect(screen.queryByRole('option', { name: 'Zarvox' })).not.toBeInTheDocument()
    fireEvent.change(screen.getByLabelText('Voice'), { target: { value: 'Google US English' } })
    expect(tempoVoice()?.name).toBe('Google US English')
    expect(screen.getByText(/sent to the voice’s maker/)).toBeInTheDocument()
    expect(spoken().at(-1)?.text).toContain('1 hour 30 minutes')
  })

  it('splits long replies into short parts without list marks', () => {
    const parts = speechParts(`**Monday**\n- ${'A short sentence here. '.repeat(20)}`)
    expect(parts[0]).toBe('Monday')
    expect(parts.length).toBeGreaterThan(2)
    expect(Math.max(...parts.map((p) => p.length))).toBeLessThanOrEqual(201)
  })
})
