import { useCallback, useEffect, useRef, useState } from 'react'

/** Loads data, keeps the last good value while reloading, and ignores answers that arrive out of order. */
export function useApi(fn, deps = [], { every } = {}) {
  const [state, set] = useState({ data: null, error: null, loading: true })
  const run = useRef(0)
  const latest = useRef(fn)
  latest.current = fn

  const reload = useCallback(async () => {
    const id = ++run.current
    try {
      const data = await latest.current()
      if (id === run.current) set({ data, error: null, loading: false })
    } catch (error) {
      if (id === run.current) set((s) => ({ data: s.data, error, loading: false }))
    }
  }, [])

  useEffect(() => {
    set({ data: null, error: null, loading: true })
    reload()
    const t = every && setInterval(() => !document.hidden && reload(), every)
    return () => {
      run.current++
      clearInterval(t)
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, deps)

  const setData = useCallback((next) => {
    run.current++
    set((s) => ({ ...s, data: typeof next === 'function' ? next(s.data) : next }))
  }, [])
  return { ...state, reload, setData }
}
