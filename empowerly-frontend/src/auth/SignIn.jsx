import { useState } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { useAuth } from '../lib/providers'
import { Button, Field } from '../ui'
import AuthShell from './AuthShell'
import CodeInput from './CodeInput'
import PasswordField from './PasswordField'

function SecondStep({ challenge, onBack }) {
  const { signIn } = useAuth()
  const [code, setCode] = useState('')
  const [spare, setSpare] = useState(false)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const check = async (c) => {
    if (busy) return
    setBusy(true)
    setError('')
    try {
      signIn(await api.auth.mfa(challenge, c))
    } catch (e) {
      if (/sign in again/i.test(e.message)) return onBack(e.message)
      setError(e.message)
      setCode('')
      setBusy(false)
    }
  }
  const swap = () => { setSpare(!spare); setCode(''); setError('') }
  return (
    <AuthShell title="One more lock" note={spare ? 'Type one of the recovery codes you saved. Each works once.' : 'Type the code your authenticator app shows for Empowerly.'} progress={spare ? 0.5 : code.length / 6}>
      <form onSubmit={(e) => { e.preventDefault(); if (spare ? code.trim() : code.length === 6) check(code) }}>
        {spare
          ? <Field label="Recovery code" autoFocus autoComplete="off" autoCapitalize="characters" spellCheck={false} placeholder="ABCDE-FGH23" required value={code} onChange={(e) => setCode(e.target.value)} />
          : <CodeInput autoFocus value={code} onChange={setCode} onFull={check} shake={error} readOnly={busy} />}
        {error && <p className="form-error" role="alert">{error}</p>}
        <Button type="submit" busy={busy} className="full">Sign in</Button>
        <Button kind="quiet" onClick={swap}>{spare ? 'Use my app instead' : 'I don’t have my phone'}</Button>
      </form>
      <p>{spare && 'No codes left? An admin can reset this for you. '}<button type="button" className="as-link" onClick={() => onBack('')}>Start again</button></p>
    </AuthShell>
  )
}

export default function SignIn() {
  const { user, signIn } = useAuth()
  const nav = useNavigate()
  const { state } = useLocation()
  const [email, setEmail] = useState(state?.email || '')
  const [password, setPassword] = useState('')
  const [challenge, setChallenge] = useState(null)
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  if (user) return <Navigate to={state?.from || '/app'} replace />
  if (challenge) return <SecondStep challenge={challenge} onBack={(why) => { setChallenge(null); setPassword(''); setError(why) }} />

  const submit = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError('')
    try {
      const res = await api.auth.login(email.trim(), password)
      if (res.mfaChallenge) setChallenge(res.mfaChallenge)
      else signIn(res)
    } catch (err) {
      if (/verify your email/i.test(err.message)) return nav('/verify', { state: { email: email.trim(), resend: true } })
      setError(err.message)
    }
    setBusy(false)
  }
  return (
    <AuthShell title="Welcome back" note="Sign in to start your day.">
      <form onSubmit={submit}>
        <Field label="Work email" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <PasswordField label="Password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} />
        {error && <p className="form-error" role="alert">{error}</p>}
        <Button type="submit" busy={busy} className="full">Sign in</Button>
      </form>
      <p><Link to="/forgot" state={{ email: email.trim() }}>Forgot your password?</Link></p>
      <p>New here? <Link to="/signup">Create an account</Link></p>
    </AuthShell>
  )
}
