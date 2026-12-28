import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { AnimatePresence, motion, useInView, useReducedMotion } from 'motion/react'

const NEWS = [
  { name: 'Forgot your password?', text: 'Get a code by email and choose a new one. It works for 10 minutes, and every device is signed out.', to: '/forgot', link: 'Reset a password' },
  { name: 'Emails with the lights on', text: 'Sign-up and reset codes now arrive in the same building as the rest of Empowerly, windows and all.', to: '/features#accounts', link: 'About accounts' },
  { name: 'More help from AI', text: 'Everyone now has 10,000 tokens a day for the assistant, skill plans and quote ideas.', to: '/features#assistant', link: 'Meet the assistant' },
  { name: 'Calls with a guest list', text: 'You need an invitation or the meeting link to get into a call, and you have to be signed in.', to: '/features#meetings', link: 'About meetings' },
]
const roll = () => Array.from({ length: 6 }, () => Math.floor(Math.random() * 10))

/** A window whose blind goes up, once, when it scrolls into view. */
function Room({ i = 0, wide, children }) {
  const ref = useRef(null)
  const lit = useInView(ref, { once: true, amount: 0.35 })
  return (
    <li ref={ref} className={`room ${wide ? 'wide' : ''} ${lit ? 'lit' : ''}`} style={{ '--wait': `${i * 0.13}s` }}>
      {children}
      <i className="blind" aria-hidden="true" />
    </li>
  )
}

/** An example of the changing code in an authenticator app. Real ones last 30 seconds. */
function CodeDemo() {
  const ref = useRef(null)
  const seen = useInView(ref)
  const still = useReducedMotion()
  const [code, setCode] = useState([4, 0, 7, 1, 9, 3])
  useEffect(() => {
    if (!seen || still) return
    const t = setInterval(() => setCode(roll()), 5000)
    return () => clearInterval(t)
  }, [seen, still])
  return (
    <div className="code-demo" ref={ref} aria-hidden="true">
      <div>
        {code.map((n, i) => (
          <span key={i}>
            <AnimatePresence initial={false}>
              <motion.b key={`${code.join('')}${i}`} initial={{ y: '100%' }} animate={{ y: 0 }} exit={{ y: '-100%' }} transition={{ delay: i * 0.06, duration: 0.4, ease: [0.2, 0.8, 0.2, 1] }}>{n}</motion.b>
            </AnimatePresence>
          </span>
        ))}
      </div>
      {!still && <i key={code.join('')} className="countdown" />}
    </div>
  )
}

export default function WhatsNew() {
  return (
    <section className="news" id="new">
      <h2>Lights that just came on</h2>
      <p>New in Empowerly, December 2026.</p>
      <ul>
        <Room wide>
          <div>
            <h3>A second lock on your account</h3>
            <p>Two-step sign-in asks for a code from a free app on your phone, so a stolen password isn’t enough. Turn it on under Your account. Eight recovery codes cover a lost phone.</p>
            <Link to="/app/account">Turn it on</Link>
          </div>
          <CodeDemo />
        </Room>
        {NEWS.map((n, i) => (
          <Room key={n.name} i={i % 2}>
            <h3>{n.name}</h3>
            <p>{n.text}</p>
            <Link to={n.to}>{n.link}</Link>
          </Room>
        ))}
      </ul>
    </section>
  )
}
