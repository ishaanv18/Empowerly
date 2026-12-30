const KEY = 'empowerly.session'

export function readSession() {
  try {
    const s = JSON.parse(localStorage.getItem(KEY))
    return s?.token && !isExpired(s.token) ? s : null
  } catch {
    return null
  }
}
export const writeSession = (s) => localStorage.setItem(KEY, JSON.stringify(s))
export const clearSession = () => localStorage.removeItem(KEY)

/** A random name for this browser, so a sign-in from another one can be noticed. It says nothing about the person. */
export function deviceId() {
  let id = localStorage.getItem('empowerly.device')
  if (!/^[a-f0-9]{32}$/.test(id || '')) {
    id = Array.from(crypto.getRandomValues(new Uint8Array(16)), (b) => b.toString(16).padStart(2, '0')).join('')
    localStorage.setItem('empowerly.device', id)
  }
  return id
}

// When the person last did something, shared by every open tab
const ACTIVE = 'empowerly.active'
export const IDLE_LIMIT = 30 * 60 * 1000
export const touch = () => localStorage.setItem(ACTIVE, Date.now())
export const idleFor = () => { const t = Number(localStorage.getItem(ACTIVE)); return t ? Date.now() - t : 0 }

export function isExpired(token) {
  try {
    const part = token.split('.')[1].replace(/-/g, '+').replace(/_/g, '/')
    const { exp } = JSON.parse(atob(part))
    return exp ? exp * 1000 < Date.now() : false
  } catch {
    return true
  }
}
