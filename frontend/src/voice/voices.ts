const STORAGE_KEY = 'focusplan.voice'

/** Joke and robot voices that macOS lists next to the real ones. */
const NOVELTY =
  /^(Albert|Bad News|Bahh|Bells|Boing|Bubbles|Cellos|Eddy|Flo|Fred|Good News|Grandma|Grandpa|Jester|Junior|Kathy|Organ|Ralph|Reed|Rocko|Sandy|Shelley|Superstar|Trinoids|Whisper|Wobble|Zarvox)\b/
/** The clearer ones among the voices devices come with. */
const CLEAR = /\b(Samantha|Ava|Allison|Susan|Zoe|Evan|Daniel|Serena|Kate|Karen|Moira|Tessa|Aria|Jenny|Guy)\b/

const language = (tag: string) => tag.toLowerCase().split(/[-_]/)[0]

function score(voice: SpeechSynthesisVoice): number {
  let points = 0
  if (/premium/i.test(voice.name)) points += 100
  if (/enhanced|natural|neural/i.test(voice.name)) points += 80
  if (CLEAR.test(voice.name)) points += 40
  if (voice.default) points += 10
  if (voice.lang.replace('_', '-').toLowerCase() === navigator.language.toLowerCase()) points += 5
  return points
}

/** Voices that suit the user's language, best first. */
export function voiceChoices(): SpeechSynthesisVoice[] {
  const all = speechSynthesis.getVoices().filter((v) => !NOVELTY.test(v.name))
  const mine = all.filter((v) => language(v.lang) === language(navigator.language))
  return (mine.length ? mine : all).toSorted((a, b) => score(b) - score(a))
}

/** Kept per browser: each device has its own voices. Empty = choose for me. */
export function chosenVoice(): string {
  try {
    return localStorage.getItem(STORAGE_KEY) ?? ''
  } catch {
    return ''
  }
}

/** Returns false when the browser won't store it. */
export function saveChosenVoice(voiceUri: string): boolean {
  try {
    localStorage.setItem(STORAGE_KEY, voiceUri)
    return true
  } catch {
    return false
  }
}

/**
 * The chosen voice, or else the best one that runs on the device: online voices send the text to their maker, so one of
 * those is used only when it was picked.
 */
export function tempoVoice(): SpeechSynthesisVoice | undefined {
  const choices = voiceChoices()
  const chosen = chosenVoice()
  return choices.find((v) => v.voiceURI === chosen) ?? choices.find((v) => v.localService)
}
