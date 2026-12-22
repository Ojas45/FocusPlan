import { fireEvent, render, screen } from '@testing-library/react'
import userEvent from '@testing-library/user-event'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import { roomTimerSound } from '../rooms/useRoomTimerSounds'
import { SoundSettings } from '../pages/settings/SoundSettings'
import { playSound } from './player'
import { DEFAULT_SOUNDS, readSoundPreferences, saveSoundPreferences } from './preferences'
import { SOUND_NOTES } from './sounds'

const started = vi.fn()
const param = () => ({ setValueAtTime: vi.fn(), exponentialRampToValueAtTime: vi.fn() })

class FakeAudioContext {
  state = 'running'
  currentTime = 0
  destination = {}
  createOscillator = () => ({ type: '', frequency: param(), connect: (n: unknown) => n, start: started, stop: vi.fn() })
  createGain = () => ({ gain: param(), connect: (n: unknown) => n })
}
vi.stubGlobal('AudioContext', FakeAudioContext)

beforeEach(() => started.mockClear())

describe('sounds', () => {
  it('plays the chosen sound, and nothing when off, silent or set to none', () => {
    playSound('timerDone')
    expect(started).toHaveBeenCalledTimes(SOUND_NOTES.chime.length)
    started.mockClear()
    saveSoundPreferences({ ...DEFAULT_SOUNDS, enabled: false })
    playSound('timerDone')
    saveSoundPreferences({ ...DEFAULT_SOUNDS, volume: 0 })
    playSound('timerDone')
    saveSoundPreferences({ ...DEFAULT_SOUNDS, sounds: { ...DEFAULT_SOUNDS.sounds, timerDone: 'none' } })
    playSound('timerDone')
    expect(started).not.toHaveBeenCalled()
  })

  it('falls back to the defaults for broken or unknown saved values', () => {
    localStorage.setItem('focusplan.sounds', 'not json')
    expect(readSoundPreferences()).toEqual(DEFAULT_SOUNDS)
    localStorage.setItem('focusplan.sounds', JSON.stringify({ volume: 900, sounds: { taskDone: 'kazoo', timerStop: 'pop' } }))
    expect(readSoundPreferences()).toEqual({ ...DEFAULT_SOUNDS, sounds: { ...DEFAULT_SOUNDS.sounds, timerStop: 'pop' } })
  })

  it('can be customised in settings, with a preview', async () => {
    render(<SoundSettings />)
    await userEvent.selectOptions(screen.getByLabelText('Task done'), 'marimba')
    expect(started).toHaveBeenCalledTimes(SOUND_NOTES.marimba.length)
    fireEvent.change(screen.getByRole('slider', { name: /Volume/ }), { target: { value: '30' } })
    expect(readSoundPreferences()).toMatchObject({ volume: 30, sounds: { taskDone: 'marimba' } })
    await userEvent.click(screen.getByRole('checkbox', { name: 'Play sounds' }))
    expect(screen.getByLabelText('Task done')).toBeDisabled()
    expect(readSoundPreferences().enabled).toBe(false)
  })
})

describe('group timer sounds', () => {
  const t = { phase: 'FOCUS' as const, round: 1, rounds: 2, paused: false, participants: ['me'], phaseEndsAt: '2027-01-01T10:25:00Z' }
  const during = Date.parse('2027-01-01T10:10:00Z')

  it('follows the timer for people in it, and stays quiet for everyone else', () => {
    expect(roomTimerSound(null, t, 'me', during)).toBe('timerStart')
    expect(roomTimerSound(t, { ...t, paused: true }, 'me', during)).toBe('timerStop')
    expect(roomTimerSound({ ...t, paused: true }, t, 'me', during)).toBe('timerStart')
    expect(roomTimerSound(t, { ...t, phase: 'BREAK' }, 'me', during)).toBe('timerDone')
    expect(roomTimerSound(t, null, 'me', during)).toBe('timerStop')
    expect(roomTimerSound(t, null, 'me', Date.parse(t.phaseEndsAt) + 500)).toBe('timerDone')
    expect(roomTimerSound(t, { ...t, participants: ['me', 'bob'] }, 'me', during)).toBeNull()
    expect(roomTimerSound(t, { ...t, paused: true }, 'bob', during)).toBeNull()
  })
})
