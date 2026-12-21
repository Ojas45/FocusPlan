import { act, render, screen } from '@testing-library/react'
import { afterEach, describe, expect, it, vi } from 'vitest'
import { TempoDemo } from './TempoDemo'

function mockReducedMotion(reduce: boolean) {
  vi.stubGlobal('matchMedia', (query: string) => ({
    matches: reduce && query.includes('reduce'),
    media: query,
    addEventListener: () => {},
    removeEventListener: () => {},
  }))
}

/** Each step schedules the next after React renders, so move the clock in small steps. */
function advance(ms: number) {
  for (let t = 0; t < ms; t += 50) act(() => vi.advanceTimersByTime(50))
}

describe('TempoDemo', () => {
  afterEach(() => {
    vi.useRealTimers()
    vi.unstubAllGlobals()
  })

  it('types the question, answers, then applies the suggestion', () => {
    mockReducedMotion(false)
    vi.useFakeTimers()
    render(<TempoDemo />)
    expect(screen.getByRole('img', { name: /example conversation with Tempo/ })).toBeInTheDocument()

    advance(2500)
    expect(screen.getByText('Am I taking on too much tomorrow?')).toBeInTheDocument()

    advance(1500)
    expect(screen.getByText(/6h 30m of tasks/)).toBeInTheDocument()

    advance(1600)
    expect(screen.getByText('Apply')).toBeInTheDocument()

    advance(1500)
    expect(screen.getByText('Applied ✓')).toBeInTheDocument()
  })

  it('shows the finished conversation without animating when motion is reduced', () => {
    mockReducedMotion(true)
    render(<TempoDemo />)
    expect(screen.getByText('Am I taking on too much tomorrow?')).toBeInTheDocument()
    expect(screen.getByText('Applied ✓')).toBeInTheDocument()
  })
})
