import { useEffect, useRef, useState } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import { Send, Sparkles, X } from 'lucide-react'
import { api } from '../lib/api'
import { useApi } from '../lib/useApi'
import { Meter } from '../ui'
import Reply from './Reply'

const IDEAS = ['How do I apply for leave?', 'What counts as late?', 'Where are my payslips?']

export default function Assistant() {
  const [open, setOpen] = useState(false)
  const [talk, setTalk] = useState([])
  const [text, setText] = useState('')
  const [busy, setBusy] = useState(false)
  const end = useRef(null)
  const usage = useApi(() => (open ? api.assistant.usage() : Promise.resolve(null)), [open])
  useEffect(() => { end.current?.scrollIntoView({ block: 'nearest' }) }, [talk, busy])

  const ask = async (q) => {
    if (!q.trim() || busy) return
    setText('')
    setTalk((t) => [...t, { me: true, text: q }])
    setBusy(true)
    try {
      const { response } = await api.assistant.ask(q.trim())
      setTalk((t) => [...t, { text: response }])
      usage.reload()
    } catch (e) {
      setTalk((t) => [...t, { text: e.message, bad: true }])
    }
    setBusy(false)
  }
  return (
    <div className="assistant">
      <AnimatePresence>
        {open && (
          <motion.section aria-label="Sahaayak, the assistant" initial={{ opacity: 0, y: 24 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0, y: 24 }}>
            <header><h2>Sahaayak</h2><button type="button" className="icon-btn" aria-label="Close assistant" onClick={() => setOpen(false)}><X size={20} /></button></header>
            <div className="lines" aria-live="polite">
              {!talk.length && (
                <div className="ideas"><p>Ask how anything in Empowerly works.</p>{IDEAS.map((i) => <button key={i} type="button" onClick={() => ask(i)}>{i}</button>)}</div>
              )}
              {talk.map((m, i) => (m.me || m.bad ? <p key={i} className={m.me ? 'mine' : 'bad'}>{m.text}</p> : <Reply key={i} text={m.text} />))}
              {busy && <p className="dots" aria-label="Thinking"><i /><i /><i /></p>}
              <span ref={end} />
            </div>
            {usage.data && <div className="usage"><span>{usage.data.requestsUsed} of {usage.data.requestsLimit} AI requests used today</span><Meter value={usage.data.requestsUsed} max={usage.data.requestsLimit} label="Daily AI requests" /></div>}
            <form onSubmit={(e) => { e.preventDefault(); ask(text) }}>
              <input className="plain-input" aria-label="Your question" placeholder="Your question" value={text} onChange={(e) => setText(e.target.value)} />
              <button className="icon-btn go" aria-label="Ask" disabled={busy || !text.trim()}><Send size={18} /></button>
            </form>
          </motion.section>
        )}
      </AnimatePresence>
      {!open && <button type="button" className="call" onClick={() => setOpen(true)}><Sparkles size={18} />Ask Sahaayak</button>}
    </div>
  )
}
