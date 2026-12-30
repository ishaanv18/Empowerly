import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import { forget } from './api'
import { clearSession, IDLE_LIMIT, idleFor, readSession, touch, writeSession } from './session'

const Auth = createContext(null)
const Toasts = createContext(() => {})
const Theme = createContext(null)
export const useAuth = () => useContext(Auth)
export const useToast = () => useContext(Toasts)
export const useTheme = () => useContext(Theme)

export function Providers({ children }) {
  const [user, setUser] = useState(() => { if (idleFor() >= IDLE_LIMIT) clearSession(); return readSession() })
  const [toasts, setToasts] = useState([])
  const [theme, setTheme] = useState(() => localStorage.getItem('empowerly.theme') || 'day')
  const [waking, setWaking] = useState(false)
  const n = useRef(0)

  const toast = useCallback((text, kind = 'ok') => {
    const id = ++n.current
    setToasts((t) => [...t.slice(-2), { id, text, kind }])
    setTimeout(() => setToasts((t) => t.filter((x) => x.id !== id)), kind === 'bad' ? 7000 : 4000)
  }, [])

  const signIn = useCallback((res) => {
    const { token, id, name, email, role, department } = res
    const s = { token, id, name, email, role, department }
    touch()
    writeSession(s)
    setUser(s)
  }, [])
  const signOut = useCallback(() => {
    clearSession()
    forget()
    setUser(null)
  }, [])

  useEffect(() => {
    const ended = () => {
      if (!readSession() && !user) return
      signOut()
      toast('Your session has ended. Sign in again.', 'bad')
    }
    const otherTab = (e) => e.key === 'empowerly.session' && setUser(readSession())
    window.addEventListener('empowerly:signed-out', ended)
    window.addEventListener('storage', otherTab)
    return () => {
      window.removeEventListener('empowerly:signed-out', ended)
      window.removeEventListener('storage', otherTab)
    }
  }, [user, signOut, toast])

  useEffect(() => {
    const told = (e) => setWaking(e.detail)
    window.addEventListener('empowerly:waking', told)
    return () => window.removeEventListener('empowerly:waking', told)
  }, [])

  useEffect(() => { localStorage.setItem('empowerly.theme', theme) }, [theme])

  const auth = useMemo(() => ({ user, signIn, signOut }), [user, signIn, signOut])
  const look = useMemo(() => ({ theme, toggle: () => setTheme((t) => (t === 'day' ? 'night' : 'day')) }), [theme])

  return (
    <Theme.Provider value={look}>
      <Toasts.Provider value={toast}>
        <Auth.Provider value={auth}>{children}</Auth.Provider>
        <div className="toasts" role="status" aria-live="polite">
          <AnimatePresence>
            {waking && (
              <motion.div key="waking" layout className="toast waking" initial={{ opacity: 0, y: 24 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, x: 40 }}>
                <span className="spin" aria-hidden="true" />
                <span>The server is waking up. This can take about two minutes, so keep this page open.</span>
              </motion.div>
            )}
            {toasts.map((t) => (
              <motion.div
                key={t.id}
                layout
                className={`toast ${t.kind}`}
                initial={{ opacity: 0, y: 24 }}
                animate={{ opacity: 1, y: 0 }}
                exit={{ opacity: 0, x: 40 }}
              >
                {t.text}
              </motion.div>
            ))}
          </AnimatePresence>
        </div>
      </Toasts.Provider>
    </Theme.Provider>
  )
}
