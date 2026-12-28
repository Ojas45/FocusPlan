import { useEffect, useRef, useState } from 'react'

export function prefersStill() {
  return typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

/** Whether the element is on screen. Always true where IntersectionObserver is missing (old browsers, tests). */
export function useInView<T extends Element>(threshold = 0.35) {
  const ref = useRef<T>(null)
  const [inView, setInView] = useState(typeof IntersectionObserver === 'undefined')
  useEffect(() => {
    const el = ref.current
    if (!el || typeof IntersectionObserver === 'undefined') return
    const observer = new IntersectionObserver(([entry]) => setInView(entry.isIntersecting), { threshold })
    observer.observe(el)
    return () => observer.disconnect()
  }, [threshold])
  return { ref, inView }
}

/**
 * Plays a looping demo: `step` counts up from 0, waiting `delays[step]` ms before each one, holds the finished scene and
 * starts again. It pauses off screen. With reduced motion it stays on the finished scene.
 */
export function useSequence<T extends Element>(delays: readonly number[], holdMs = 5000) {
  const still = prefersStill()
  const { ref, inView } = useInView<T>()
  const [step, setStep] = useState(still ? delays.length : 0)
  useEffect(() => {
    if (still || !inView) return
    const done = step >= delays.length
    const timer = window.setTimeout(() => setStep(done ? 0 : step + 1), done ? holdMs : delays[step])
    return () => window.clearTimeout(timer)
  }, [still, inView, step, delays, holdMs])
  return { ref, step, replay: () => setStep(0) }
}
