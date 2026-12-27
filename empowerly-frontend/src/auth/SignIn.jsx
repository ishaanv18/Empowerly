import { useState } from 'react'
import { Link, Navigate, useLocation, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { useAuth } from '../lib/providers'
import { Button, Field } from '../ui'
import AuthShell from './AuthShell'
import PasswordField from './PasswordField'

export default function SignIn() {
  const { user, signIn } = useAuth()
  const nav = useNavigate()
  const { state } = useLocation()
  const [email, setEmail] = useState(state?.email || '')
  const [password, setPassword] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  if (user) return <Navigate to={state?.from || '/app'} replace />

  const submit = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError('')
    try {
      signIn(await api.auth.login(email.trim(), password))
    } catch (err) {
      if (/verify your email/i.test(err.message)) return nav('/verify', { state: { email: email.trim(), resend: true } })
      setError(err.message)
      setBusy(false)
    }
  }
  return (
    <AuthShell title="Welcome back" note="Sign in to start your day.">
      <form onSubmit={submit}>
        <Field label="Work email" type="email" autoComplete="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <PasswordField label="Password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} />
        {error && <p className="form-error" role="alert">{error}</p>}
        <Button type="submit" busy={busy} className="full">Sign in</Button>
      </form>
      <p>New here? <Link to="/signup">Create an account</Link></p>
    </AuthShell>
  )
}
