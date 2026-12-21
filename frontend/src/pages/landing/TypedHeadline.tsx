import { useEffect, useState } from 'react'
import styles from './TypedHeadline.module.css'

const TYPE_MS = 85
const ERASE_MS = 40
const HOLD_MS = 2600
const GAP_MS = 500

function prefersStill() {
  return typeof window.matchMedia === 'function' && window.matchMedia('(prefers-reduced-motion: reduce)').matches
}

/**
 * The landing headline, typed out, held, erased and typed again in a loop. Screen readers get the whole line once;
 * the full text also sits invisibly underneath so the layout never jumps. Static with reduced motion.
 */
export function TypedHeadline({ text, className }: { text: string; className?: string }) {
  const still = prefersStill()
  const [count, setCount] = useState(still ? text.length : 0)
  const [erasing, setErasing] = useState(false)

  useEffect(() => {
    if (still) return
    let wait: number
    if (!erasing) wait = count < text.length ? TYPE_MS : HOLD_MS
    else wait = count > 0 ? ERASE_MS : GAP_MS
    const timer = window.setTimeout(() => {
      if (!erasing) {
        if (count < text.length) setCount(count + 1)
        else setErasing(true)
      } else if (count > 0) setCount(count - 1)
      else setErasing(false)
    }, wait)
    return () => window.clearTimeout(timer)
  }, [still, count, erasing, text])

  return (
    <h1 className={`${styles.headline} ${className ?? ''}`}>
      <span className={styles.srOnly}>{text}</span>
      <span className={styles.stage} aria-hidden="true">
        <span className={styles.ghost}>{text}</span>
        <span className={styles.typed}>
          {text.slice(0, count)}
          {!still && <span className={styles.caret} />}
        </span>
      </span>
    </h1>
  )
}
