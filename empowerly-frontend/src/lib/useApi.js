import { useCallback, useLayoutEffect, useRef, useState } from 'react'

/**
 * Loads data, keeps the last good value while reloading, and ignores answers that arrive out of order.
 * A page opened again starts with what it showed last. Pass `fresh` where old values would be a problem,
 * such as a form that copies them.
 */
export function useApi(fn, deps = [], { every, fresh } = {}) {
  const [state, set] = useState({ data: null, error: null, loading: true })
  const run = useRef(0)
  const latest = useRef(fn)
  latest.current = fn

  const load = useCallback(async (opening) => {
    const id = ++run.current
    try {
      const answer = latest.current()
      if (opening && answer?.seen !== undefined) set({ data: answer.seen, error: null, loading: false })
      const data = await answer
      if (id === run.current) set({ data, error: null, loading: false })
    } catch (error) {
      if (id === run.current) set((s) => ({ data: s.data, error, loading: false }))
    }
  }, [])
  const reload = useCallback(() => load(false), [load])

  // Before the browser paints, so remembered data never flashes a loading state first
  useLayoutEffect(() => {
    set({ data: null, error: null, loading: true })
    load(!fresh)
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
