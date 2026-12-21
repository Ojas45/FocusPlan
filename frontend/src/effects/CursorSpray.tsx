import { useEffect, useRef } from 'react'
import styles from './CursorSpray.module.css'

/** Design-token colours the spray picks from, so it follows the light and dark themes. */
const COLOR_TOKENS = ['--accent', '--goal-sage', '--goal-ochre', '--goal-rose', '--goal-mist', '--now']
const MAX_PARTICLES = 220

type Particle = { x: number; y: number; vx: number; vy: number; size: number; life: number; max: number; color: string }

/**
 * A spray of small coloured particles from the cursor tip as the mouse moves, on every page. Drawn on one canvas that
 * never takes clicks. Off for touch screens and for anyone who prefers reduced motion.
 */
export function CursorSpray() {
  const canvasRef = useRef<HTMLCanvasElement>(null)

  useEffect(() => {
    const canvas = canvasRef.current
    if (!canvas || typeof window.matchMedia !== 'function') return
    const fine = window.matchMedia('(hover: hover) and (pointer: fine)')
    const still = window.matchMedia('(prefers-reduced-motion: reduce)')
    if (!fine.matches || still.matches) return
    const ctx = canvas.getContext('2d')
    if (!ctx) return

    const particles: Particle[] = []
    let colors: string[] = []
    let colorsReadAt = 0
    let frame = 0
    let last = performance.now()
    let lastX: number | null = null
    let lastY: number | null = null

    const resize = () => {
      const dpr = Math.min(window.devicePixelRatio || 1, 2)
      canvas.width = Math.round(window.innerWidth * dpr)
      canvas.height = Math.round(window.innerHeight * dpr)
      ctx.setTransform(dpr, 0, 0, dpr, 0, 0)
    }
    const palette = () => {
      const now = performance.now()
      if (now - colorsReadAt > 1000 || colors.length === 0) {
        const css = getComputedStyle(document.documentElement)
        colors = COLOR_TOKENS.map((t) => css.getPropertyValue(t).trim()).filter(Boolean)
        colorsReadAt = now
      }
      return colors
    }

    const tick = (now: number) => {
      const dt = Math.min(now - last, 40)
      last = now
      ctx.clearRect(0, 0, window.innerWidth, window.innerHeight)
      for (let i = particles.length - 1; i >= 0; i--) {
        const p = particles[i]
        p.life += dt
        if (p.life >= p.max) {
          particles.splice(i, 1)
          continue
        }
        p.vx *= 0.94
        p.vy = p.vy * 0.94 + 0.012 * dt
        p.x += p.vx * dt * 0.06
        p.y += p.vy * dt * 0.06
        const left = 1 - p.life / p.max
        ctx.globalAlpha = left * 0.9
        ctx.fillStyle = p.color
        ctx.beginPath()
        ctx.arc(p.x, p.y, p.size * (0.4 + 0.6 * left), 0, Math.PI * 2)
        ctx.fill()
      }
      ctx.globalAlpha = 1
      frame = particles.length > 0 ? requestAnimationFrame(tick) : 0
    }

    const onMove = (e: PointerEvent) => {
      if (e.pointerType !== 'mouse') return
      const x = e.clientX
      const y = e.clientY
      const dx = lastX === null ? 0 : x - lastX
      const dy = lastY === null ? 0 : y - lastY
      lastX = x
      lastY = y
      const speed = Math.hypot(dx, dy)
      const count = Math.min(5, Math.max(1, Math.round(speed / 8)))
      const cols = palette()
      for (let i = 0; i < count && cols.length > 0; i++) {
        if (particles.length >= MAX_PARTICLES) particles.shift()
        const angle = Math.random() * Math.PI * 2
        const burst = 0.6 + Math.random() * 1.8
        particles.push({
          x: x + (Math.random() - 0.5) * 4,
          y: y + (Math.random() - 0.5) * 4,
          // Spray outward, drifting a little against the direction of travel.
          vx: Math.cos(angle) * burst - dx * 0.05,
          vy: Math.sin(angle) * burst - dy * 0.05,
          size: 1.5 + Math.random() * 2.5,
          life: 0,
          max: 420 + Math.random() * 380,
          color: cols[Math.floor(Math.random() * cols.length)],
        })
      }
      if (!frame) {
        last = performance.now()
        frame = requestAnimationFrame(tick)
      }
    }
    const onLeave = () => {
      lastX = null
      lastY = null
    }

    resize()
    window.addEventListener('resize', resize)
    window.addEventListener('pointermove', onMove, { passive: true })
    document.documentElement.addEventListener('pointerleave', onLeave)
    return () => {
      cancelAnimationFrame(frame)
      window.removeEventListener('resize', resize)
      window.removeEventListener('pointermove', onMove)
      document.documentElement.removeEventListener('pointerleave', onLeave)
    }
  }, [])

  return <canvas ref={canvasRef} className={styles.canvas} aria-hidden="true" />
}
