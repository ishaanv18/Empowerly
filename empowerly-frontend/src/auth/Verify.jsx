import { useEffect, useRef, useState } from 'react'
import { Link, Navigate, useLocation } from 'react-router-dom'
import { api } from '../lib/api'
import { useAuth, useToast } from '../lib/providers'
import { Button } from '../ui'
import AuthShell from './AuthShell'
import CodeInput from './CodeInput'

const LIFE = 300
export default function Verify() {
  const { user, signIn } = useAuth()
  const { state } = useLocation()
  const toast = useToast()
  const email = state?.email
  const [code, setCode] = useState('')
  const [left, setLeft] = useState(state?.resend ? 0 : LIFE)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(null)
  const input = useRef(null)
  const ends = useRef(Date.now() + (state?.resend ? 0 : LIFE * 1000))
  const asked = useRef(false)

  const resend = async () => {
    setBusy('resend')
    setError('')
    try {
      await api.auth.resend(email)
      ends.current = Date.now() + LIFE * 1000
      setLeft(LIFE)
      setCode('')
      toast(`A new code is on its way to ${email}`)
      input.current?.focus()
    } catch (e) {
      setError(e.message)
    } finally {
      setBusy(null)
    }
  }
  useEffect(() => {
    if (state?.resend && email && !asked.current) { asked.current = true; resend() }
    const t = setInterval(() => setLeft(Math.max(0, Math.round((ends.current - Date.now()) / 1000))), 1000)
    return () => clearInterval(t)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  if (user) return <Navigate to="/app" replace />
  if (!email) return <Navigate to="/signin" replace />

  const check = async (otp) => {
    setBusy('check')
    setError('')
    try {
      signIn(await api.auth.verify(email, otp))
    } catch (e) {
      setError(e.message)
      setCode('')
      setBusy(null)
      input.current?.focus()
    }
  }
  return (
    <AuthShell title="Check your email" note={<>We sent a six-digit code to <b>{email}</b>.</>} progress={code.length / 6}>
      <form onSubmit={(e) => { e.preventDefault(); if (code.length === 6) check(code) }}>
        <CodeInput ref={input} autoFocus value={code} onChange={setCode} onFull={(v) => !busy && check(v)} shake={error} readOnly={busy === 'check'} />
        {error && <p className="form-error" role="alert">{error}</p>}
        <p>{left > 0 ? `The code works for another ${Math.floor(left / 60)}:${String(left % 60).padStart(2, '0')}.` : 'If the code has run out, ask for a new one.'}</p>
        <Button kind="quiet" onClick={resend} busy={busy === 'resend'}>Send a new code</Button>
      </form>
      <p>Wrong address? <Link to="/signup">Start again</Link></p>
    </AuthShell>
  )
}
