import { useEffect, useRef } from 'react'

const EVENT = 'focusplan:data-changed'

/** Tells open pages that tasks or blocks changed somewhere else (e.g. from the assistant). */
export function notifyDataChanged() {
  window.dispatchEvent(new Event(EVENT))
}

/** Calls {@code reload} whenever {@link notifyDataChanged} fires. */
export function useDataChanged(reload: () => void) {
  const latest = useRef(reload)
  useEffect(() => {
    latest.current = reload
  })
  useEffect(() => {
    const handler = () => latest.current()
    window.addEventListener(EVENT, handler)
    return () => window.removeEventListener(EVENT, handler)
  }, [])
}
