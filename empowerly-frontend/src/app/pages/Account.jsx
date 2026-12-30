import { useMemo, useState } from 'react'
import { flushSync } from 'react-dom'
import { useNavigate } from 'react-router-dom'
import { motion } from 'motion/react'
import { api } from '../../lib/api'
import { qr } from '../../lib/qr'
import { useApi } from '../../lib/useApi'
import { useAuth, useToast } from '../../lib/providers'
import { words } from '../../lib/format'
import { Button, Field, Load, Modal, PageHead, Panel, Status, useAction } from '../../ui'
import CodeInput from '../../auth/CodeInput'
import PasswordField from '../../auth/PasswordField'

/** The QR code switches on row by row, like the office windows. */
function Qr({ text }) {
  const rows = useMemo(() => qr(text), [text])
  if (!rows) return null
  const n = rows.length
  return (
    <svg className="qr" viewBox={`-4 -4 ${n + 8} ${n + 8}`} role="img" aria-label="QR code for your authenticator app" shapeRendering="crispEdges">
      {rows.map((r, y) => (
        <motion.path key={y} d={r.map((on, x) => (on ? `M${x} ${y}h1v1h-1z` : '')).join('')} initial={{ opacity: 0 }} animate={{ opacity: 1 }} transition={{ delay: ((y * 7) % n) * 0.018, duration: 0.15 }} />
      ))}
    </svg>
  )
}

function RecoveryCodes({ codes, onDone }) {
  const toast = useToast()
  const [kept, setKept] = useState(false)
  const text = `Empowerly recovery codes\nEach one works once, in place of a code from your app.\n\n${codes.join('\n')}\n`
  const copy = async () => {
    try { await navigator.clipboard.writeText(text); toast('Copied. Paste them somewhere safe.') } catch { toast('Copying was blocked. Save them as a file instead.', 'bad') }
  }
  const save = () => {
    const a = document.createElement('a')
    a.href = URL.createObjectURL(new Blob([text], { type: 'text/plain' }))
    a.download = 'empowerly-recovery-codes.txt'
    a.click()
    setTimeout(() => URL.revokeObjectURL(a.href), 1000)
  }
  return (
    <>
      <p>If you lose your phone, these let you in. Each works once, and they won’t be shown again.</p>
      <ol className="spare-keys">{codes.map((c, i) => <motion.li key={c} initial={{ opacity: 0, y: 8 }} animate={{ opacity: 1, y: 0 }} transition={{ delay: i * 0.05 }}>{c}</motion.li>)}</ol>
      <div className="actions"><Button kind="quiet" onClick={save}>Save as a file</Button><Button kind="quiet" onClick={copy}>Copy</Button></div>
      <label className="check"><input type="checkbox" checked={kept} onChange={(e) => setKept(e.target.checked)} /> I’ve kept these somewhere other than my phone</label>
      <div className="actions end"><Button disabled={!kept} onClick={onDone}>Done</Button></div>
    </>
  )
}

const TITLE = { setup: 'Confirm it’s you', scan: 'Connect your app', codes: 'Keep your recovery codes', off: 'Turn off two-step sign-in', renew: 'Get new recovery codes' }

export default function Account() {
  const { user, signOut } = useAuth()
  const nav = useNavigate()
  const toast = useToast()
  const mfa = useApi(() => api.account.mfa())
  const team = useApi(() => api.team.view())
  // Signing out sends people to the sign-in page, so that has to finish before going on to the reset page
  const resetPassword = () => {
    api.security.signedOut().catch(() => {})
    flushSync(signOut)
    nav('/forgot', { state: { email: user.email } })
  }
  const [run, busy] = useAction()
  const [step, setStep] = useState(null)
  const [password, setPassword] = useState('')
  const [code, setCode] = useState('')
  const [app, setApp] = useState(null)
  const [codes, setCodes] = useState([])

  const go = (next) => { setPassword(''); setCode(''); setStep(next) }
  const close = () => { go(null); setApp(null); setCodes([]); mfa.reload() }
  // Recovery codes are shown once, so a stray click outside must not lose them.
  const dismiss = () => (step === 'codes' ? toast('Save your recovery codes first, then press Done.') : close())
  const send = (work, next) => async (e) => {
    e?.preventDefault?.()
    const out = await run('mfa', work)
    if (out) next(out)
    else setCode('')
  }
  const begin = send(() => api.account.setup(password), (out) => { setApp(out); go('scan') })
  const confirm = (c) => send(() => api.account.enable(c), (out) => { setCodes(out.recoveryCodes); setApp(null); go('codes') })()
  const renew = send(() => api.account.recoveryCodes(password, code), (out) => { setCodes(out.recoveryCodes); go('codes') })
  const off = send(() => api.account.disable(password, code), close)
  const field = <PasswordField label="Your password" autoComplete="current-password" required value={password} onChange={(e) => setPassword(e.target.value)} />
  const both = <>{field}<Field label="Code from your app" hint="Or one of your recovery codes" autoComplete="one-time-code" required value={code} onChange={(e) => setCode(e.target.value)} /></>
  const cancel = <Button kind="quiet" onClick={close}>Cancel</Button>

  return (
    <>
      <PageHead title="Your account" note={`${user.email}. ${words(user.role)}, ${words(user.department)}.${team.data ? (team.data.manager ? ` You report to ${team.data.manager}.` : ' No manager set.') : ''}`} />
      <Panel title="Password">
        <p>Your bell tells you when your account is used from a browser it hasn’t seen before. If that wasn’t you, reset your password. It signs out every device.</p>
        <div className="actions"><Button kind="quiet" onClick={resetPassword}>Reset password</Button></div>
      </Panel>
      <Panel title="Two-step sign-in" action={mfa.data && <Status value={mfa.data.enabled ? 'ACTIVE' : 'OFF'} label={mfa.data.enabled ? 'On' : 'Off'} />}>
        <Load of={mfa}>
          {(m) => m.enabled ? (
            <>
              <p>Signing in takes your password and a code from your authenticator app.</p>
              <p>{m.recoveryCodesLeft === 0 ? 'You have no recovery codes left. Get new ones now, in case you lose your phone.' : `You have ${m.recoveryCodesLeft} recovery ${m.recoveryCodesLeft === 1 ? 'code' : 'codes'} left.`}</p>
              <div className="actions"><Button kind={m.recoveryCodesLeft < 3 ? 'primary' : 'quiet'} onClick={() => go('renew')}>Get new recovery codes</Button><Button kind="quiet" onClick={() => go('off')}>Turn off</Button></div>
            </>
          ) : (
            <>
              <p>Add a second lock to your account. After your password, you type a code from a free app on your phone, so a stolen password isn’t enough to get in.</p>
              <p>Works with Google Authenticator, Microsoft Authenticator, Authy and others.</p>
              <div className="actions"><Button onClick={() => go('setup')}>Turn on two-step sign-in</Button></div>
            </>
          )}
        </Load>
      </Panel>
      <Modal open={!!step} onClose={dismiss} title={TITLE[step] || ''}>
        {step === 'setup' && <form onSubmit={begin}>{field}<div className="actions end">{cancel}<Button type="submit" busy={busy}>Continue</Button></div></form>}
        {step === 'scan' && app && (
          <form onSubmit={(e) => { e.preventDefault(); if (code.length === 6) confirm(code) }}>
            <p>Scan this with your authenticator app, then type the code it shows.</p>
            <Qr text={app.uri} />
            <details><summary>Can’t scan it?</summary><p>Add an account by hand in the app and type this key:</p><code className="app-key">{app.secret.match(/.{1,4}/g).join(' ')}</code></details>
            <CodeInput value={code} onChange={setCode} onFull={confirm} readOnly={!!busy} label="Code from your app" />
            <div className="actions end">{cancel}<Button type="submit" busy={busy}>Turn on</Button></div>
          </form>
        )}
        {step === 'codes' && <RecoveryCodes codes={codes} onDone={close} />}
        {step === 'renew' && <form onSubmit={renew}><p>Your old recovery codes will stop working.</p>{both}<div className="actions end">{cancel}<Button type="submit" busy={busy}>Get new codes</Button></div></form>}
        {step === 'off' && <form onSubmit={off}><p>Your password alone will be enough to sign in.</p>{both}<div className="actions end">{cancel}<Button type="submit" kind="danger" busy={busy}>Turn off</Button></div></form>}
      </Modal>
    </>
  )
}
