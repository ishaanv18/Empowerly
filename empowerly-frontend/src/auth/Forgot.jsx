import { useRef, useState } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { useAuth, useToast } from '../lib/providers'
import { Button, Field } from '../ui'
import AuthShell from './AuthShell'
import CodeInput from './CodeInput'
import NewPassword, { badSymbol, strength } from './NewPassword'

export default function Forgot() {
  const { user } = useAuth()
  const { state } = useLocation()
  const nav = useNavigate()
  const toast = useToast()
  const [email, setEmail] = useState(state?.email || '')
  const [sent, setSent] = useState(false)
  const [code, setCode] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(null)
  const first = useRef(null)
  if (user) return <Navigate to="/app" replace />

  const attempt = async (key, work) => {
    setBusy(key)
    setError('')
    try { await work() } catch (e) { setError(e.message) } finally { setBusy(null) }
  }
  const ask = () => attempt('ask', async () => {
    await api.auth.forgot(email.trim())
    if (sent) toast('A new code is on its way. Only the newest one works.')
    setSent(true)
    setCode('')
    first.current?.focus()
  })
  const change = () => {
    if (code.length < 6) return setError('Type the six-digit code from the email.')
    if (strength(password) < 1) return setError(badSymbol(password) ? 'The password uses a symbol that isn’t accepted.' : 'Your new password still needs the points above.')
    attempt('change', async () => {
      await api.auth.reset(email.trim(), code, password)
      toast('Your password was changed. Sign in with the new one.')
      nav('/signin', { state: { email: email.trim() }, replace: true })
    })
  }

  if (!sent)
    return (
      <AuthShell title="Forgot your password?" note="Type your work email and we’ll send a code to choose a new one.">
        <form onSubmit={(e) => { e.preventDefault(); ask() }}>
          <Field label="Work email" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
          {error && <p className="form-error" role="alert">{error}</p>}
          <Button type="submit" busy={busy === 'ask'} className="full">Send me a code</Button>
        </form>
        <p>Remembered it? <Link to="/signin">Sign in</Link></p>
      </AuthShell>
    )
  return (
    <AuthShell title="Choose a new password" note={<>If <b>{email.trim()}</b> has an account, a code is on its way. It works for 10 minutes.</>} progress={(code.length / 6 + strength(password)) / 2}>
      <form onSubmit={(e) => { e.preventDefault(); change() }}>
        <CodeInput ref={first} autoFocus value={code} onChange={setCode} shake={error} label="Six-digit code from the email" />
        <NewPassword label="New password" value={password} onChange={(e) => setPassword(e.target.value)} />
        {error && <p className="form-error" role="alert">{error}</p>}
        <Button type="submit" busy={busy === 'change'} className="full">Change password</Button>
        <Button kind="quiet" onClick={ask} busy={busy === 'ask'}>Send a new code</Button>
      </form>
      <p>This signs you out everywhere else. <Link to="/signin">Back to sign in</Link></p>
    </AuthShell>
  )
}
