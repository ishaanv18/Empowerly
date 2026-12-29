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
