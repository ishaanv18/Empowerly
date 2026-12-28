import { useEffect, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { AnimatePresence, motion } from 'motion/react'
import { FEATURES } from './feature-list'
import { Tabs } from '../ui'

export default function Features() {
  const [who, setWho] = useState('Everyone')
  // A link such as /features#meetings opens that room
  const { hash } = useLocation()
  const [open, setOpen] = useState(hash.slice(1) || 'accounts')
  useEffect(() => { if (hash) setOpen(hash.slice(1)) }, [hash])
  const shown = FEATURES.filter((f) => who === 'Everyone' || f.who.includes(who))
  return (
    <div className="page-noon">
      <header className="site-head">
        <h1 className="wake"><span>Every room,</span> <span>and what’s in it</span></h1>
        <p>{FEATURES.length} features. Open one for the rules it follows, or pick a role to see only what that person gets.</p>
        <Tabs value={who} onChange={setWho} options={['Everyone', 'Employee', 'HR', 'Admin'].map((r) => [r, r])} />
      </header>
      <ul className="rooms">
        <AnimatePresence initial={false}>
          {shown.map((f) => {
            const on = open === f.id
            return (
              <motion.li key={f.id} id={f.id} layout="position" className={on ? 'on' : ''} exit={{ opacity: 0 }} transition={{ duration: 0.3 }}>
                <button type="button" aria-expanded={on} onClick={() => setOpen(on ? null : f.id)}>
                  <h2>{f.name}</h2>
                  <span>{f.line}</span>
                  <i aria-hidden="true" />
                </button>
                <AnimatePresence initial={false}>
                  {on && (
                    <motion.div initial={{ height: 0 }} animate={{ height: 'auto' }} exit={{ height: 0 }} transition={{ duration: 0.35, ease: [0.2, 0.8, 0.2, 1] }}>
                      <div className="inside">
                        <ul>{f.points.map((p) => <li key={p}>{p}</li>)}</ul>
                        <p>For {f.who.length === 3 ? 'everyone' : 'HR and admins'}</p>
                      </div>
                    </motion.div>
                  )}
                </AnimatePresence>
              </motion.li>
            )
          })}
        </AnimatePresence>
      </ul>
      <section className="site-end">
        <h2>Come in and look around</h2>
        <Link to="/signup" className="btn primary">Create account</Link>
      </section>
    </div>
  )
}
