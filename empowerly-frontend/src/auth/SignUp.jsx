import { useState } from 'react'
import { Link, Navigate, useNavigate } from 'react-router-dom'
import { api } from '../lib/api'
import { useAuth } from '../lib/providers'
import { isoDay } from '../lib/format'
import { Button, Field, Select } from '../ui'
import AuthShell from './AuthShell'
import PasswordField from './PasswordField'

// Mirrors SignupRequest.java. The server's own validation messages never reach the browser, so check here first.
const RULES = [
  ['8 characters or more', (p) => p.length >= 8],
  ['An upper-case letter', (p) => /[A-Z]/.test(p)],
  ['A lower-case letter', (p) => /[a-z]/.test(p)],
  ['A number', (p) => /\d/.test(p)],
  ['One of @ $ ! % * ? &', (p) => /[@$!%*?&]/.test(p)],
]

export default function SignUp() {
  const { user } = useAuth()
  const nav = useNavigate()
  const [f, setF] = useState({ name: '', email: '', dateOfBirth: '', department: '', password: '' })
  const [error, setError] = useState('')
  const [taken, setTaken] = useState(false)
  const [busy, setBusy] = useState(false)
  if (user) return <Navigate to="/app" replace />

  const set = (k) => ({ value: f[k], required: true, onChange: (e) => setF({ ...f, [k]: e.target.value }) })
  const badChar = f.password && !/^[A-Za-z\d@$!%*?&]*$/.test(f.password)
  const met = RULES.filter(([, ok]) => ok(f.password)).length
  const parts = [f.name.trim().length >= 2, /^\S+@\S+\.\S+$/.test(f.email), !!f.dateOfBirth, !!f.department]
  const progress = (parts.filter(Boolean).length + (badChar ? 0 : met / RULES.length)) / (parts.length + 1)

  const submit = async (e) => {
    e.preventDefault()
    setError('')
    setTaken(false)
    if (progress < 1) return setError(badChar ? 'The password uses a symbol that isn’t accepted.' : 'Finish the details above first.')
    setBusy(true)
    const email = f.email.trim()
    try {
      await api.auth.signup({ ...f, name: f.name.trim(), email })
      nav('/verify', { state: { email } })
    } catch (err) {
      setTaken(/already registered/i.test(err.message))
      setError(err.message)
      setBusy(false)
    }
  }

  return (
    <AuthShell title="Create your account" note="Each detail you fill in lights part of the building." progress={progress}>
      <form onSubmit={submit}>
        <Field label="Full name" autoComplete="name" minLength={2} maxLength={100} {...set('name')} />
        <Field label="Work email" type="email" autoComplete="email" {...set('email')} />
        <div className="row">
          <Field label="Date of birth" type="date" max={isoDay(new Date(Date.now() - 864e5))} autoComplete="bday" {...set('dateOfBirth')} />
          <Select label="Department" options={[['', 'Choose one'], ['FINANCE', 'Finance'], ['HR', 'HR'], ['BACKEND', 'Backend'], ['FRONTEND', 'Frontend'], ['DEVOPS', 'DevOps']]} {...set('department')} />
        </div>
        <PasswordField label="Password" autoComplete="new-password" error={badChar && 'Only letters, numbers and @ $ ! % * ? & are accepted.'} {...set('password')} />
        <ul className="ticks rules">{RULES.map(([t, ok]) => <li key={t} className={ok(f.password) ? 'done' : ''}>{t}</li>)}</ul>
        {error && (
          <p className="form-error" role="alert">
            {error}{' '}
            {taken && <>If you never finished signing up, <Link to="/verify" state={{ email: f.email.trim(), resend: true }}>get a new code</Link>.</>}
          </p>
        )}
        <Button type="submit" busy={busy} className="full">Create account</Button>
      </form>
      <p>New accounts start as employees. An admin can change that later.</p>
      <p>Already have one? <Link to="/signin">Sign in</Link></p>
    </AuthShell>
  )
}
