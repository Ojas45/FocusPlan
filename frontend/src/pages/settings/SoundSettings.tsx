import { useState } from 'react'
import { Button } from '../../components/Button'
import { SelectField } from '../../components/Field'
import { previewSound } from '../../sound/player'
import { DEFAULT_SOUNDS, readSoundPreferences, saveSoundPreferences, type SoundPreferences } from '../../sound/preferences'
import { SOUND_EVENTS, SOUND_LABELS, type SoundId } from '../../sound/sounds'
import styles from './SettingsPage.module.css'

export function SoundSettings() {
  const [preferences, setPreferences] = useState(readSoundPreferences)
  const [saved, setSaved] = useState(true)

  function update(next: SoundPreferences) {
    setPreferences(next)
    setSaved(saveSoundPreferences(next))
  }

  const { enabled, volume, sounds } = preferences
  return (
    <section className={styles.section} aria-labelledby="sounds-heading">
      <h2 id="sounds-heading" className={styles.heading}>
        Sounds
      </h2>
      <label className={styles.toggle}>
        <input type="checkbox" checked={enabled} onChange={(e) => update({ ...preferences, enabled: e.target.checked })} />
        Play sounds
      </label>
      <fieldset className={styles.sounds} disabled={!enabled}>
        <legend className={styles.srOnly}>Volume and sounds</legend>
        <label className={styles.volume}>
          Volume
          <input
            type="range"
            min={0}
            max={100}
            step={5}
            value={volume}
            aria-valuetext={`${volume}%`}
            onChange={(e) => update({ ...preferences, volume: Number(e.target.value) })}
          />
          <span className="tabular">{volume}%</span>
        </label>
        {SOUND_EVENTS.map(({ id, label }) => (
          <div key={id} className={styles.soundRow}>
            <SelectField
              label={label}
              value={sounds[id]}
              onChange={(e) => {
                const choice = e.target.value as SoundId
                update({ ...preferences, sounds: { ...sounds, [id]: choice } })
                previewSound(choice, volume)
              }}
            >
              {Object.entries(SOUND_LABELS).map(([value, name]) => (
                <option key={value} value={value}>
                  {name}
                </option>
              ))}
            </SelectField>
            <Button
              variant="ghost"
              aria-label={`Play: ${label}`}
              disabled={sounds[id] === 'none' || volume === 0}
              onClick={() => previewSound(sounds[id], volume)}
            >
              Play
            </Button>
          </div>
        ))}
        <div>
          <Button variant="ghost" onClick={() => update({ ...DEFAULT_SOUNDS })}>
            Reset sounds
          </Button>
        </div>
      </fieldset>
      <p className={styles.text}>
        {saved
          ? 'Saved in this browser, so each device can sound different.'
          : 'Your browser won’t store this, so it won’t be remembered.'}
      </p>
    </section>
  )
}
