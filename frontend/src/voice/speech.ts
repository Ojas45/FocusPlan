const STORAGE_KEY = 'focusplan.readReplies'
/** Chrome goes silent partway through long texts, so they are read a few sentences at a time. */
const MAX_PART = 200

/** Kept per browser, like the sounds: you may want it at home and not in the office. */
export function readsRepliesAloud(): boolean {
  try {
    return localStorage.getItem(STORAGE_KEY) === 'on'
  } catch {
    return false
  }
}

/** Returns false when the browser won't store it. */
export function saveReadsRepliesAloud(on: boolean): boolean {
  try {
    localStorage.setItem(STORAGE_KEY, on ? 'on' : 'off')
    return true
  } catch {
    return false
  }
}

export function canSpeak(): boolean {
  return 'speechSynthesis' in window && 'SpeechSynthesisUtterance' in window
}

/** Without list dashes and asterisks, which some voices read out, in parts short enough to be read reliably. */
export function speechParts(text: string): string[] {
  const parts: string[] = []
  for (const line of text.split('\n')) {
    const clean = line.replace(/^\s*[-*•]\s+/, '').replaceAll('**', '').trim()
    let part = ''
    for (const sentence of clean.split(/(?<=[.!?])\s+/)) {
      if (part && part.length + sentence.length > MAX_PART) {
        parts.push(part)
        part = ''
      }
      part = part ? `${part} ${sentence}` : sentence
    }
    if (part) parts.push(part)
  }
  return parts
}

/** Browsers load their voices only once asked, and answer the first time with none. Ask before one is needed. */
export function loadVoices(): void {
  if (canSpeak()) speechSynthesis.getVoices()
}

/** A voice that runs on the device if there is one: online voices send the text to their maker. */
function deviceVoice(): SpeechSynthesisVoice | undefined {
  const local = speechSynthesis.getVoices().filter((v) => v.localService)
  const language = navigator.language.split('-')[0]
  return local.find((v) => v.default) ?? local.find((v) => v.lang.startsWith(language)) ?? local[0]
}

let run = 0
/** Chrome drops utterances nobody holds on to, and their end event with them. */
let held: SpeechSynthesisUtterance[] = []

/** Reads `text` instead of anything being read now. `onEnd` runs when it finishes or fails, not when it's stopped. */
export function speak(text: string, onEnd: (failed: boolean) => void): void {
  stopSpeaking()
  const mine = run
  const done = (failed: boolean) => {
    if (run !== mine) return
    stopSpeaking()
    onEnd(failed)
  }
  const voice = deviceVoice()
  held = speechParts(text).map((part) => {
    const utterance = new SpeechSynthesisUtterance(part)
    if (voice) {
      utterance.voice = voice
      utterance.lang = voice.lang
    }
    utterance.onerror = () => done(true)
    return utterance
  })
  const last = held.at(-1)
  if (!last) return done(false)
  last.onend = () => done(false)
  for (const utterance of held) speechSynthesis.speak(utterance)
}

/** Safari only speaks after a click; a silent word on that click lets the reply be read when it arrives. */
export function prepareToSpeak(): void {
  const silent = new SpeechSynthesisUtterance(' ')
  silent.volume = 0
  speechSynthesis.speak(silent)
}

export function stopSpeaking(): void {
  run++
  held = []
  if (canSpeak()) speechSynthesis.cancel()
}
