import { useCallback, useEffect, useId, useRef, useState } from 'react'
import { createPortal } from 'react-dom'
import { AnimatePresence, motion } from 'motion/react'
import { X } from 'lucide-react'
import { useToast } from '../lib/providers'
import { words } from '../lib/format'

export function Button({ kind = 'primary', small, busy, children, className = '', ...rest }) {
  return (
    <button type="button" className={`btn ${kind} ${small ? 'small' : ''} ${className}`} disabled={busy || rest.disabled} {...rest}>
      {busy && <span className="spin" aria-hidden="true" />}
      {children}
    </button>
  )
}

export function Field({ label, hint, error, as: Tag = 'input', children, className = '', ...rest }) {
  const id = useId()
  return (
    <div className={`field ${error ? 'has-error' : ''} ${className}`}>
      <label htmlFor={id}>{label}</label>
      <Tag id={id} aria-invalid={!!error} aria-describedby={hint || error ? `${id}-h` : undefined} {...rest}>
        {children}
      </Tag>
      {(error || hint) && <small id={`${id}-h`}>{error || hint}</small>}
    </div>
  )
}
export const Select = ({ options, ...p }) => (
  <Field as="select" {...p}>
    {options.map((o) => {
      const [v, l] = Array.isArray(o) ? o : [o, words(o)]
      return <option key={v} value={v}>{l}</option>
    })}
  </Field>
)
export const Area = (p) => <Field as="textarea" rows={4} {...p} />

const TONE = {
  APPROVED: 'good', PRESENT: 'good', ACTIVE: 'good', RESOLVED: 'good', SUCCESS: 'good', JOINED: 'good', ACCEPTED: 'good', IN_PROGRESS: 'good', COMPLETED: 'good', CHECKED_IN: 'good',
  PENDING: 'wait', PENDING_APPROVAL: 'wait', LATE: 'wait', HALF_DAY: 'wait', SUBMITTED: 'wait', REVIEWED: 'wait', WARNING: 'wait', INVITED: 'wait', NEW: 'wait',
  REJECTED: 'bad', ABSENT: 'bad', FAILURE: 'bad', CRITICAL: 'bad', CANCELLED: 'bad', DECLINED: 'bad',
}
export const Status = ({ value, label }) =>
  value ? <span className={`status ${TONE[value] || 'calm'}`}>{label || words(value)}</span> : <span>–</span>

export const Avatar = ({ name = '?', size = 36 }) => (
  <span className="avatar" style={{ width: size, height: size, fontSize: size * 0.38 }} aria-hidden="true">
    {name.trim().split(/\s+/).slice(0, 2).map((p) => p[0]).join('').toUpperCase()}
  </span>
)

export function PageHead({ title, children, note }) {
  return (
    <header className="page-head">
      <div>
        <h1>{title}</h1>
        {note && <p>{note}</p>}
      </div>
      {children && <div className="actions">{children}</div>}
    </header>
  )
}

export function Panel({ title, action, children, className = '' }) {
  return (
    <section className={`panel ${className}`}>
      {(title || action) && (
        <header>
          <h2>{title}</h2>
          {action}
        </header>
      )}
      {children}
    </section>
  )
}

export const Empty = ({ title, children }) => (
  <div className="empty">
    <svg viewBox="0 0 88 60" width="88" height="60" aria-hidden="true">
      {[0, 1, 2, 3, 4, 5].map((i) => (
        <rect key={i} x={4 + (i % 3) * 28} y={4 + Math.floor(i / 3) * 28} width="24" height="22" rx="2" className={i === 4 ? 'lit' : ''} />
      ))}
    </svg>
    <strong>{title}</strong>
    {children && <p>{children}</p>}
  </div>
)

/** One place for the three states every loaded list has. */
export function Load({ of, empty, children }) {
  const { data, error, loading, reload } = of
  if (loading) return <div className="skeleton" aria-label="Loading"><i /><i /><i /></div>
  if (error && !data)
    return (
      <div className="problem" role="alert">
        <p>{error.message}</p>
        <Button kind="quiet" small onClick={reload}>Try again</Button>
      </div>
    )
  if (empty && (!data || data.length === 0)) return empty
  return children(data)
}

export function Table({ head, rows, onRow }) {
  return (
    <div className="table-wrap">
      <table>
        <thead><tr>{head.map((h) => <th key={h} scope="col">{h}</th>)}</tr></thead>
        <tbody>
          {rows.map(({ key, cells }) => (
            <tr key={key} onClick={onRow && (() => onRow(key))} className={onRow ? 'click' : ''}>
              {cells.map((c, i) => <td key={i} data-l={head[i]}>{c}</td>)}
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

export function Tabs({ value, onChange, options }) {
  const id = useId()
  return (
    <div className="tabs" role="group">
      {options.map(([v, l, count]) => (
        <button key={v} type="button" aria-pressed={v === value} onClick={() => onChange(v)}>
          {v === value && <motion.i layoutId={id} transition={{ type: 'spring', stiffness: 500, damping: 38 }} />}
          <span>{l}{count > 0 && <b>{count}</b>}</span>
        </button>
      ))}
    </div>
  )
}

export function Modal({ open, onClose, title, wide, children }) {
  const ref = useRef(null)
  const close = useRef(onClose)
  close.current = onClose
  const id = useId()
  useEffect(() => {
    if (!open) return
    const before = document.activeElement
    const key = (e) => {
      if (e.key === 'Escape') close.current()
      if (e.key !== 'Tab' || !ref.current) return
      const items = ref.current.querySelectorAll('button:not(:disabled),input,select,textarea,a[href]')
      const [first, last] = [items[0], items[items.length - 1]]
      if (e.shiftKey && document.activeElement === first) { e.preventDefault(); last.focus() }
      else if (!e.shiftKey && document.activeElement === last) { e.preventDefault(); first.focus() }
    }
    document.addEventListener('keydown', key)
    document.body.style.overflow = 'hidden'
    requestAnimationFrame(() => (ref.current?.querySelector('input,select,textarea') || ref.current?.querySelector('button'))?.focus())
    return () => {
      document.removeEventListener('keydown', key)
      document.body.style.overflow = ''
      before?.focus?.()
    }
  }, [open])
  return createPortal(
    <AnimatePresence>
      {open && (
        <motion.div className="scrim" initial={{ opacity: 0 }} animate={{ opacity: 1 }} exit={{ opacity: 0 }} onMouseDown={(e) => e.target === e.currentTarget && onClose()}>
          <motion.div
            ref={ref} role="dialog" aria-modal="true" aria-labelledby={id} className={`modal ${wide ? 'wide' : ''}`}
            initial={{ y: 40 }} animate={{ y: 0 }} exit={{ y: 24 }} transition={{ type: 'spring', stiffness: 420, damping: 36 }}
          >
            <header>
              <h2 id={id}>{title}</h2>
              <button type="button" className="icon-btn" onClick={onClose} aria-label="Close"><X size={20} /></button>
            </header>
            {children}
          </motion.div>
        </motion.div>
      )}
    </AnimatePresence>,
    document.querySelector('.app') || document.body,
  )
}

/** Runs a server action with a busy flag and says how it went. */
export function useAction() {
  const toast = useToast()
  const [busy, setBusy] = useState(null)
  const run = useCallback(
    async (key, fn, done) => {
      setBusy(key)
      try {
        const out = await fn()
        if (done) toast(typeof done === 'function' ? done(out) : done)
        return out === undefined || out === null ? true : out
      } catch (e) {
        toast(e.message, 'bad')
        return false
      } finally {
        setBusy(null)
      }
    },
    [toast],
  )
  return [run, busy]
}

/** ask({title, body, label, note}) resolves to false, or to the typed note (true when no note is asked for). */
export function useConfirm() {
  const [q, setQ] = useState(null)
  const [note, setNote] = useState('')
  const ask = useCallback((opts) => new Promise((resolve) => { setNote(''); setQ({ ...opts, resolve }) }), [])
  const end = (v) => { q?.resolve(v); setQ(null) }
  const ui = (
    <Modal open={!!q} onClose={() => end(false)} title={q?.title || ''}>
      <form onSubmit={(e) => { e.preventDefault(); end(q.note ? note.trim() || ' ' : true) }}>
        {q?.body && <p>{q.body}</p>}
        {q?.note && <Area label={q.note} value={note} onChange={(e) => setNote(e.target.value)} required={q.required} rows={3} />}
        <div className="actions end">
          <Button kind="quiet" onClick={() => end(false)}>Cancel</Button>
          <Button type="submit" kind={q?.danger ? 'danger' : 'primary'}>{q?.label}</Button>
        </div>
      </form>
    </Modal>
  )
  return [ask, ui]
}

export const Meter = ({ value, max, label }) => (
  <div className="meter" role="img" aria-label={label}>
    <motion.i initial={{ scaleX: 0 }} animate={{ scaleX: max ? Math.min(1, Math.max(0, value / max)) : 0 }} transition={{ duration: 0.7, ease: [0.2, 0.8, 0.2, 1] }} />
  </div>
)
