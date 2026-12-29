import { useState } from 'react'
import { canSpeak, readsRepliesAloud, saveReadsRepliesAloud } from '../../voice/speech'
import styles from './SettingsPage.module.css'

/** Hidden in browsers that can't speak. */
export function VoiceSettings() {
  const [on, setOn] = useState(readsRepliesAloud)
  const [saved, setSaved] = useState(true)
  if (!canSpeak()) return null
  return (
    <section className={styles.section} aria-labelledby="voice-heading">
      <h2 id="voice-heading" className={styles.heading}>
        Tempo’s voice
      </h2>
      <label className={styles.toggle}>
        <input
          type="checkbox"
          checked={on}
          onChange={(e) => {
            setOn(e.target.checked)
            setSaved(saveReadsRepliesAloud(e.target.checked))
          }}
        />
        Read Tempo’s replies aloud
      </label>
      <p className={styles.text}>
        {saved
          ? 'New replies are read as they arrive. Saved in this browser only. You can also press “Read aloud” on any one reply.'
          : 'Your browser won’t store this, so it won’t be remembered.'}
      </p>
    </section>
  )
}
