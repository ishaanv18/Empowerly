import { useEffect, useState } from 'react'
import { api } from '../lib/api'
import { useAuth, useToast } from '../lib/providers'
import { IDLE_LIMIT, idleFor, readSession, touch } from '../lib/session'
import { Button, Modal } from '../ui'

const WARN = 2 * 60 * 1000
const SIGNS = ['pointerdown', 'pointermove', 'keydown', 'wheel', 'touchstart', 'scroll']

/** Signs people out after 30 minutes without activity in any tab, and warns them two minutes before. */
export function Idle() {
  const { signOut } = useAuth()
  const toast = useToast()
  const [left, setLeft] = useState(0)

  useEffect(() => {
    if (!idleFor()) touch()
    const check = () => {
      const idle = idleFor()
      if (idle < IDLE_LIMIT) return setLeft(idle >= IDLE_LIMIT - WARN ? Math.ceil((IDLE_LIMIT - idle) / 1000) : 0)
      if (readSession()) api.security.signedOut().catch(() => {})
      signOut()
      toast('You were signed out after 30 minutes without activity.', 'bad')
    }
    // Once the warning is up, only its button counts. After the limit, moving the mouse must not bring the session back.
    const active = () => { const idle = idleFor(); if (idle >= IDLE_LIMIT) check(); else if (idle > 5000 && idle < IDLE_LIMIT - WARN) touch() }
    check()
    const t = setInterval(check, 1000)
    SIGNS.forEach((s) => window.addEventListener(s, active, { passive: true, capture: true }))
    return () => { clearInterval(t); SIGNS.forEach((s) => window.removeEventListener(s, active, { capture: true })) }
  }, [signOut, toast])

  const stay = () => { if (idleFor() < IDLE_LIMIT) { touch(); setLeft(0) } }
  return (
    <Modal open={left > 0} onClose={stay} title="Are you still there?">
      <p>You’ll be signed out in {left > 60 ? `${Math.floor(left / 60)} min ${left % 60} sec` : `${left} seconds`} because nothing has happened for a while. Anything you haven’t saved will be lost.</p>
      <div className="actions end"><Button onClick={stay}>Stay signed in</Button></div>
    </Modal>
  )
}
