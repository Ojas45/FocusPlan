import { useCallback, useEffect, useRef, useState } from 'react'

/** The parts of the browser's SpeechRecognition we use; TypeScript doesn't ship types for it. */
type Recognition = {
  lang: string
  continuous: boolean
  interimResults: boolean
  onresult: ((e: { results: ArrayLike<ArrayLike<{ transcript: string }>> }) => void) | null
  onerror: ((e: { error: string }) => void) | null
  onend: (() => void) | null
  start: () => void
  stop: () => void
  abort: () => void
}
type RecognitionConstructor = new () => Recognition

function recognitionConstructor(): RecognitionConstructor | undefined {
  const w = window as { SpeechRecognition?: RecognitionConstructor; webkitSpeechRecognition?: RecognitionConstructor }
  return w.SpeechRecognition ?? w.webkitSpeechRecognition
}

/** False in Firefox, for example. */
export function canDictate(): boolean {
  return recognitionConstructor() !== undefined
}

const MESSAGES: Record<string, string> = {
  'not-allowed': 'The microphone is blocked. Allow it for this site in your browser’s settings, then try again.',
  'service-not-allowed': 'Your browser has speech recognition turned off. You can type instead.',
  'audio-capture': 'No microphone was found. Connect one, or type instead.',
  'no-speech': 'Nothing was heard. Try again, a little closer to the microphone.',
  network: 'Your browser couldn’t reach its speech service. Try again, or type instead.',
}
const OTHER = 'Speech didn’t work in this browser. You can type instead.'

/**
 * Turns speech into text with the browser's own speech recognition; the audio never reaches FocusPlan.
 * `onText` gets everything heard since `start`, again and again as the browser refines it.
 */
export function useDictation(onText: (heard: string) => void, onError: (message: string) => void) {
  const [listening, setListening] = useState(false)
  const current = useRef<Recognition | null>(null)
  const handlers = useRef({ onText, onError })
  useEffect(() => {
    handlers.current = { onText, onError }
  })

  /** Ends now and ignores anything still being worked out, so nothing lands in the box after sending. */
  const cancel = useCallback(() => {
    const recognition = current.current
    current.current = null
    recognition?.abort()
    setListening(false)
  }, [])

  /** Stops the microphone but keeps the last words. */
  const finish = useCallback(() => current.current?.stop(), [])

  const start = useCallback(() => {
    const Recognition = recognitionConstructor()
    if (!Recognition || current.current) return
    const recognition = new Recognition()
    recognition.lang = navigator.language
    recognition.interimResults = true
    // Chrome on Android repeats words in continuous mode, so there it stops at the first pause instead.
    recognition.continuous = !/Android/i.test(navigator.userAgent)
    recognition.onresult = (e) => {
      if (current.current !== recognition) return
      const heard = Array.from(e.results, (r) => r[0].transcript.trim()).filter(Boolean).join(' ')
      handlers.current.onText(heard)
    }
    recognition.onerror = (e) => {
      if (current.current !== recognition || e.error === 'aborted') return
      handlers.current.onError(MESSAGES[e.error] ?? OTHER)
    }
    recognition.onend = () => {
      if (current.current !== recognition) return
      current.current = null
      setListening(false)
    }
    current.current = recognition
    try {
      recognition.start()
      setListening(true)
    } catch {
      current.current = null
      handlers.current.onError(OTHER)
    }
  }, [])

  useEffect(() => cancel, [cancel])

  return { listening, start, finish, cancel }
}
