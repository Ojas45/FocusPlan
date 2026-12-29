import { useEffect, useRef, useState, type FormEvent, type KeyboardEvent } from 'react'
import { aiApi, type AiStatus } from '../api/ai'
import { chatApi, type ChatAction, type ChatMessage, type ChatSummary } from '../api/chat'
import { describeError } from '../api/errors'
import { Alert } from '../components/Alert'
import { Button } from '../components/Button'
import { CloseIcon, MicIcon, SendIcon } from '../components/icons'
import { Spinner } from '../components/Spinner'
import { notifyDataChanged } from '../lib/dataEvents'
import { TempoMark } from '../components/TempoMark'
import { canSpeak, loadVoices, prepareToSpeak, readsRepliesAloud, speak, stopSpeaking } from '../voice/speech'
import { canDictate, useDictation } from '../voice/useDictation'
import styles from './AssistantPanel.module.css'

const STARTERS = [
  "What's on my plate this week?",
  'Am I taking on too much tomorrow?',
  'Help me break a goal into tasks',
  'Plan my week around my classes',
]

/** The API's limit for one message. */
const MAX_MESSAGE = 2000

const STATUS_LABEL: Record<ChatAction['status'], string> = {
  PROPOSED: '',
  APPLIED: 'Applied',
  DISMISSED: 'Dismissed',
}

type Props = { open: boolean; onClose: () => void }

/** The planning assistant: a chat that can read the planner and suggest changes the user applies. */
export function AssistantPanel({ open, onClose }: Props) {
  const [status, setStatus] = useState<AiStatus | null>(null)
  const [chats, setChats] = useState<ChatSummary[]>([])
  const [chatId, setChatId] = useState<string | null>(null)
  const [messages, setMessages] = useState<ChatMessage[]>([])
  const [draft, setDraft] = useState('')
  const [sending, setSending] = useState(false)
  const [busyAction, setBusyAction] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [loaded, setLoaded] = useState(false)
  const listRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)
  const openRef = useRef(open)
  /** What was in the box when the microphone was switched on; speech is added after it. */
  const typedBefore = useRef('')
  /** Whether the message in the box was spoken, at least partly: then the reply is spoken too. */
  const spoken = useRef(false)
  const [speakingId, setSpeakingId] = useState<string | null>(null)
  const dictation = useDictation(
    (heard) => {
      spoken.current = true
      setDraft([typedBefore.current, heard].filter(Boolean).join(' ').slice(0, MAX_MESSAGE))
    },
    setError,
  )
  const cancelDictation = dictation.cancel

  // Closing the panel or leaving the page switches the microphone and the voice off.
  useEffect(() => {
    openRef.current = open
    if (!open) return
    loadVoices()
    return () => {
      openRef.current = false
      cancelDictation()
      stopSpeaking()
      setSpeakingId(null)
    }
  }, [open, cancelDictation])

  useEffect(() => {
    if (!open || loaded) return
    let cancelled = false
    Promise.all([aiApi.status(), chatApi.list()])
      .then(([s, c]) => {
        if (cancelled) return
        setStatus(s)
        setChats(c)
        setLoaded(true)
      })
      .catch((e) => !cancelled && setError(describeError(e).message))
    return () => {
      cancelled = true
    }
  }, [open, loaded])

  useEffect(() => {
    if (open) inputRef.current?.focus()
  }, [open])

  useEffect(() => {
    if (!open) return
    const onKey = (e: globalThis.KeyboardEvent) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', onKey)
    return () => window.removeEventListener('keydown', onKey)
  }, [open, onClose])

  useEffect(() => {
    const list = listRef.current
    if (list) list.scrollTop = list.scrollHeight
  }, [messages, sending])

  function hush() {
    stopSpeaking()
    setSpeakingId(null)
  }

  function readAloud(message: ChatMessage) {
    setSpeakingId(message.id)
    speak(message.content, (failed) => {
      setSpeakingId(null)
      if (failed) setError('Your browser couldn’t read that aloud. Press “Read aloud” to try again.')
    })
  }

  function toggleMicrophone() {
    if (dictation.listening) {
      dictation.finish()
      return
    }
    hush() // or it would hear itself
    setError(null)
    typedBefore.current = draft.trim()
    dictation.start()
  }

  async function openChat(id: string) {
    hush()
    setError(null)
    if (!id) {
      setChatId(null)
      setMessages([])
      return
    }
    try {
      const chat = await chatApi.get(id)
      setChatId(chat.id)
      setMessages(chat.messages)
    } catch (e) {
      setError(describeError(e).message)
    }
  }

  function newChat() {
    hush()
    setChatId(null)
    setMessages([])
    setError(null)
    inputRef.current?.focus()
  }

  async function deleteChat() {
    if (!chatId) return
    setError(null)
    try {
      await chatApi.remove(chatId)
      setChats((list) => list.filter((c) => c.id !== chatId))
      newChat()
    } catch (e) {
      setError(describeError(e).message)
    }
  }

  async function send(text: string) {
    const message = text.trim()
    if (!message || sending) return
    dictation.cancel()
    hush()
    const wasSpoken = spoken.current
    spoken.current = false
    const readReply = canSpeak() && (wasSpoken || readsRepliesAloud())
    if (readReply) prepareToSpeak()
    setError(null)
    setSending(true)
    setDraft('')
    const pending: ChatMessage = {
      id: 'pending',
      role: 'USER',
      content: message,
      actions: [],
      createdAt: new Date().toISOString(),
    }
    setMessages((list) => [...list, pending])
    try {
      const result = await chatApi.send(message, chatId)
      setChatId(result.chat.id)
      setMessages((list) => [...list.filter((m) => m.id !== 'pending'), result.message, result.reply])
      setChats((list) => [result.chat, ...list.filter((c) => c.id !== result.chat.id)])
      setStatus((s) => (s ? { ...s, chatMessagesLeftToday: result.messagesLeftToday } : s))
      if (readReply && openRef.current) readAloud(result.reply)
    } catch (e) {
      setMessages((list) => list.filter((m) => m.id !== 'pending'))
      setDraft(message)
      spoken.current = wasSpoken
      setError(describeError(e).message)
    } finally {
      setSending(false)
      inputRef.current?.focus()
    }
  }

  function onSubmit(e: FormEvent) {
    e.preventDefault()
    void send(draft)
  }

  function onKeyDown(e: KeyboardEvent<HTMLTextAreaElement>) {
    if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
      e.preventDefault()
      void send(draft)
    }
  }

  async function act(message: ChatMessage, index: number, what: 'apply' | 'dismiss') {
    if (!chatId) return
    setError(null)
    setBusyAction(`${message.id}:${index}`)
    try {
      const updated = await (what === 'apply'
        ? chatApi.apply(chatId, message.id, index)
        : chatApi.dismiss(chatId, message.id, index))
      setMessages((list) => list.map((m) => (m.id === updated.id ? updated : m)))
      if (what === 'apply') notifyDataChanged()
    } catch (e) {
      setError(describeError(e).message)
    } finally {
      setBusyAction(null)
    }
  }

  async function applyAll(message: ChatMessage) {
    for (let i = 0; i < message.actions.length; i++) {
      if (message.actions[i].status === 'PROPOSED') await act(message, i, 'apply')
    }
  }

  const unavailable = status !== null && !status.available

  return (
    <aside
      id="assistant"
      className={styles.panel}
      data-open={open}
      aria-label="Tempo, AI assistant"
      aria-hidden={!open}
    >
      <header className={styles.header}>
        <div className={styles.heading}>
          <TempoMark />
          <div>
            <h2 className={styles.title}>Tempo</h2>
            <p className={styles.subtitle}>Your AI planning assistant</p>
          </div>
        </div>
        <button type="button" className={styles.iconButton} onClick={onClose} aria-label="Close Tempo">
          <CloseIcon />
        </button>
      </header>

      <div className={styles.chatBar}>
        <label className={styles.visuallyHidden} htmlFor="assistant-chat">
          Chat
        </label>
        <select
          id="assistant-chat"
          className={styles.select}
          value={chatId ?? ''}
          onChange={(e) => void openChat(e.target.value)}
        >
          <option value="">New chat</option>
          {chats.map((c) => (
            <option key={c.id} value={c.id}>
              {c.title}
            </option>
          ))}
        </select>
        <Button variant="ghost" onClick={newChat} disabled={!chatId}>
          New
        </Button>
        <Button variant="ghost" onClick={() => void deleteChat()} disabled={!chatId}>
          Delete
        </Button>
      </div>

      <div className={styles.messages} ref={listRef} aria-live="polite">
        {unavailable ? (
          <p className={styles.empty}>Tempo isn&rsquo;t set up on this server yet.</p>
        ) : messages.length === 0 && !sending ? (
          <div className={styles.intro}>
            <p>
              Hi, I&rsquo;m Tempo. Ask me about your plan, think a goal through with me, or ask for changes. Nothing
              changes until you press Apply on a suggestion.
            </p>
            <div className={styles.starters}>
              {STARTERS.map((s) => (
                <button key={s} type="button" className={styles.starter} onClick={() => void send(s)} disabled={!loaded}>
                  {s}
                </button>
              ))}
            </div>
          </div>
        ) : (
          messages.map((m) => (
            <div key={m.id} className={m.role === 'USER' ? styles.mine : styles.theirs}>
              {m.role === 'USER' ? <p className={styles.text}>{m.content}</p> : <ReplyText text={m.content} />}
              {m.role === 'ASSISTANT' && canSpeak() && (
                <button
                  type="button"
                  className={styles.readAloud}
                  onClick={() => (speakingId === m.id ? hush() : readAloud(m))}
                >
                  {speakingId === m.id ? 'Stop reading' : 'Read aloud'}
                </button>
              )}
              {m.actions.length > 0 && (
                <ul className={styles.actions}>
                  {m.actions.map((a, i) => (
                    <li key={i} className={styles.action} data-status={a.status}>
                      <span className={styles.actionText}>{a.summary}</span>
                      {a.status === 'PROPOSED' ? (
                        <span className={styles.actionButtons}>
                          <Button
                            onClick={() => void act(m, i, 'apply')}
                            loading={busyAction === `${m.id}:${i}`}
                            disabled={busyAction !== null}
                          >
                            Apply
                          </Button>
                          <Button
                            variant="ghost"
                            onClick={() => void act(m, i, 'dismiss')}
                            disabled={busyAction !== null}
                          >
                            Dismiss
                          </Button>
                        </span>
                      ) : (
                        <span className={styles.actionStatus}>
                          {STATUS_LABEL[a.status]}
                          {a.result ? ` \u00b7 ${a.result}` : ''}
                        </span>
                      )}
                    </li>
                  ))}
                </ul>
              )}
              {m.actions.filter((a) => a.status === 'PROPOSED').length > 1 && (
                <Button variant="ghost" onClick={() => void applyAll(m)} disabled={busyAction !== null}>
                  Apply all
                </Button>
              )}
            </div>
          ))
        )}
        {sending && (
          <div className={styles.theirs}>
            <Spinner label="Tempo is writing" />
          </div>
        )}
      </div>

      {error && (
        <div className={styles.error}>
          <Alert>{error}</Alert>
        </div>
      )}

      <form className={styles.composer} onSubmit={onSubmit}>
        <div className={styles.inputRow}>
          <label className={styles.visuallyHidden} htmlFor="assistant-input">
            Message
          </label>
          <textarea
            id="assistant-input"
            ref={inputRef}
            className={styles.input}
            rows={2}
            maxLength={MAX_MESSAGE}
            placeholder="Ask Tempo about your plan, or for a change"
            value={draft}
            onChange={(e) => {
              // Typing takes over from speaking, so a late word can't overwrite it.
              dictation.cancel()
              setDraft(e.target.value)
              if (!e.target.value) spoken.current = false
            }}
            onKeyDown={onKeyDown}
            disabled={unavailable}
          />
          {canDictate() && (
            <button
              type="button"
              className={styles.mic}
              onClick={toggleMicrophone}
              disabled={sending || unavailable}
              aria-pressed={dictation.listening}
              aria-label="Speak your message"
              title={dictation.listening ? 'Stop listening' : 'Speak your message'}
            >
              <MicIcon />
            </button>
          )}
          <button
            type="submit"
            className={styles.send}
            disabled={!draft.trim() || sending || unavailable}
            aria-label="Send"
          >
            <SendIcon />
          </button>
        </div>
        <p className={styles.listening} role="status">
          {dictation.listening && 'Listening. Check the words before you press Send.'}
        </p>
        {status?.available && (
          <p className={styles.note}>
            Your messages and your tasks, goals and calendar (titles, days, times, estimates; not notes) are sent to{' '}
            {status.provider}. {status.chatMessagesLeftToday} messages left today.
            {canDictate() &&
              ' If you use the microphone, your browser turns speech into text and may send the audio to its maker (Google, in Chrome). FocusPlan never gets the recording.'}
          </p>
        )}
      </form>
    </aside>
  )
}

/** The assistant's plain-text reply: paragraphs, and lines starting with "- " or "* " as bulleted lists. */
function ReplyText({ text }: { text: string }) {
  const blocks: { list: boolean; lines: string[] }[] = []
  for (const raw of text.split('\n')) {
    const line = raw.trim()
    if (!line) {
      blocks.push({ list: false, lines: [] })
      continue
    }
    const item = /^[-*\u2022]\s+(.*)$/.exec(line)
    const last = blocks.at(-1)
    if (item) {
      if (last?.list) last.lines.push(item[1])
      else blocks.push({ list: true, lines: [item[1]] })
    } else if (last && !last.list && last.lines.length > 0) {
      last.lines.push(line)
    } else {
      blocks.push({ list: false, lines: [line] })
    }
  }
  return (
    <div className={styles.reply}>
      {blocks
        .filter((b) => b.lines.length > 0)
        .map((b, i) =>
          b.list ? (
            <ul key={i} className={styles.replyList}>
              {b.lines.map((l, j) => (
                <li key={j}>{l}</li>
              ))}
            </ul>
          ) : (
            <p key={i} className={styles.text}>
              {b.lines.join('\n')}
            </p>
          ),
        )}
    </div>
  )
}
