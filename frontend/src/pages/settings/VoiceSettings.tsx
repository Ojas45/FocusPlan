import { useEffect, useState } from 'react'
import { Button } from '../../components/Button'
import { SelectField } from '../../components/Field'
import { canSpeak, readsRepliesAloud, saveReadsRepliesAloud, speak, stopSpeaking } from '../../voice/speech'
import { chosenVoice, saveChosenVoice, voiceChoices } from '../../voice/voices'
import styles from './SettingsPage.module.css'

const SAMPLE = 'Hi, I’m Tempo. You have 1h 30m of focus planned today, starting at 9:30.'

/** Hidden in browsers that can't speak. */
export function VoiceSettings() {
  return canSpeak() ? <TempoVoice /> : null
}

function TempoVoice() {
  const [always, setAlways] = useState(readsRepliesAloud)
  const [voice, setVoice] = useState(chosenVoice)
  const [voices, setVoices] = useState(voiceChoices)
  const [saved, setSaved] = useState(true)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    // Browsers load their voices in the background and say so when they're there.
    const synth = speechSynthesis
    const load = () => setVoices(voiceChoices())
    synth.addEventListener?.('voiceschanged', load)
    return () => {
      synth.removeEventListener?.('voiceschanged', load)
      stopSpeaking()
    }
  }, [])

  function play() {
    setFailed(false)
    speak(SAMPLE, setFailed)
  }

  const online = voices.find((v) => v.voiceURI === voice)?.localService === false
  return (
    <section className={styles.section} aria-labelledby="voice-heading">
      <h2 id="voice-heading" className={styles.heading}>
        Tempo’s voice
      </h2>
      <div className={styles.soundRow}>
        <SelectField
          label="Voice"
          value={voices.some((v) => v.voiceURI === voice) ? voice : ''}
          onChange={(e) => {
            setVoice(e.target.value)
            setSaved(saveChosenVoice(e.target.value))
            play()
          }}
        >
          <option value="">Best on this device</option>
          {voices.map((v) => (
            <option key={v.voiceURI} value={v.voiceURI}>
              {v.name}
              {v.localService ? '' : ' (online)'}
            </option>
          ))}
        </SelectField>
        <Button variant="ghost" aria-label="Play Tempo’s voice" onClick={play}>
          Play
        </Button>
      </div>
      {failed && <p className={styles.text}>That voice didn’t work here. Try another one.</p>}
      {online && (
        <p className={styles.text}>This is an online voice: what Tempo says is sent to the voice’s maker to be read.</p>
      )}
      <label className={styles.toggle}>
        <input
          type="checkbox"
          checked={always}
          onChange={(e) => {
            setAlways(e.target.checked)
            setSaved(saveReadsRepliesAloud(e.target.checked))
          }}
        />
        Read every reply aloud
      </label>
      <p className={styles.text}>
        {saved
          ? 'When you speak to Tempo, it always answers out loud. Turn this on to hear replies to typed messages too. Saved in this browser only.'
          : 'Your browser won’t store this, so it won’t be remembered.'}
      </p>
    </section>
  )
}
