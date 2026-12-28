import { useEffect, useState } from 'react'
import { motion, useReducedMotion } from 'motion/react'
import { Button, Tabs } from '../ui'

const FLOORS = ['Browser', 'Security filter', 'Controller', 'Service', 'Database']
const TRIPS = {
  checkin: ['Check in', ['Sends POST /api/attendance/checkin with your token', 'Reads the token, confirms you still exist and notes your role', 'AttendanceController works out whose day this is', 'Refuses a second check-in, marks you late after 10:00, writes an audit entry', 'Saves today’s attendance record']],
  leave: ['Approve leave', ['HR sends POST /api/leave/approve/{id} with a remark', 'Token checked, role attached', 'LeaveController passes on the request and the approver', 'Checks the approver is HR or admin, takes days off the balance, fills in attendance', 'Updates leave, balance and attendance records']],
  skills: ['Plan skills', ['Sends POST /api/skills/generate', 'Token checked', 'SkillDevelopmentController asks for a plan', 'Checks your daily AI allowance, sends role and department to Groq, reads the answer', 'Saves the plan and the tokens it used']],
}

const LIMITS = [['5 min', 'a sign-up code lasts'], ['24 h', 'a sign-in lasts'], ['10:00', 'after this, you are late'], ['8 h', 'before overtime starts'], ['10 min', 'a password reset code lasts'], ['30 s', 'before your app shows a new code'], ['10,000', 'AI tokens a day, each'], ['50', 'AI requests a day, each'], ['40 / 60', 'self and HR weight in a review'], ['00:00', 'open days are closed']]

const STACK = [
  ['Interface', 'React 19, Vite, Motion', 'This site and the app behind sign-in'],
  ['Server', 'Java 17, Spring Boot 3.2', 'REST API, scheduled jobs, PDF letters'],
  ['Security', 'Spring Security, JWT, BCrypt', 'Signed tokens, hashed passwords, authenticator codes'],
  ['Data', 'MongoDB', 'One record for everything; codes expire by themselves'],
  ['Live calls', 'WebRTC, STOMP over SockJS', 'Browsers connect directly after an introduction'],
  ['AI', 'Groq, Llama 3.3 70B', 'Assistant, skill plans, quote ideas'],
  ['Email', 'Brevo', 'Sign-up and reset codes, contact notifications'],
]
const API = [['Attendance', '/api/attendance', 9], ['Chat', '/api/chat', 9], ['Leave', '/api/leave', 11], ['Meetings', '/api/meetings', 11], ['Reviews', '/api/reviews', 15], ['Payroll', '/api/payroll', 15], ['Feedback', '/api/feedback', 10], ['Motivation wall', '/api/motivation', 9], ['Security', '/api/security', 11], ['Documents', '/api/documents', 7], ['Audit log', '/api/audit-logs', 5], ['People', '/api/users', 8], ['Sign-in', '/api/auth', 7], ['Two-step sign-in', '/api/account/mfa', 5], ['Skills', '/api/skills', 4], ['Contact', '/api/contact', 4], ['Assistant, usage, stats', '/api/chatbot …', 3]]

export default function HowItWorks() {
  const [trip, setTrip] = useState('checkin')
  const [floor, setFloor] = useState(0)
  const [playing, setPlaying] = useState(false)
  const still = useReducedMotion()
  const steps = TRIPS[trip][1]
  useEffect(() => {
    if (!playing) return
    if (floor === FLOORS.length - 1) return setPlaying(false)
    const t = setTimeout(() => setFloor((f) => f + 1), 1500)
    return () => clearTimeout(t)
  }, [playing, floor])

  return (
    <div className="page-dusk">
      <header className="site-head">
        <h1 className="wake"><span>What happens</span> <span>when you press it</span></h1>
        <p>Every action takes the lift from your browser down to the database and back. Pick one and ride along.</p>
      </header>

      <section className="lift">
        <div className="lift-controls">
          <Tabs value={trip} onChange={(t) => { setTrip(t); setFloor(0); setPlaying(false) }} options={Object.entries(TRIPS).map(([k, [l]]) => [k, l])} />
          <Button onClick={() => { setFloor(0); setPlaying(true) }} disabled={playing}>Send the request</Button>
        </div>
        <ol>
          {FLOORS.map((f, i) => (
            <li key={f} className={i === floor ? 'here' : i < floor ? 'past' : ''}>
              <button type="button" onClick={() => { setPlaying(false); setFloor(i) }} aria-current={i === floor ? 'step' : undefined}>
                <strong>{f}</strong><span>{steps[i]}</span>
              </button>
              {i === floor && <motion.i layoutId="lift-car" transition={still ? { duration: 0 } : { type: 'spring', stiffness: 160, damping: 22 }} aria-hidden="true" />}
            </li>
          ))}
        </ol>
      </section>

      <section className="limits">
        <h2>House rules, in numbers</h2>
        <dl>{LIMITS.map(([n, t]) => <div key={t}><dt>{n}</dt><dd>{t}</dd></div>)}</dl>
      </section>

      <section className="two-up">
        <div>
          <h2>Built with</h2>
          <table><tbody>{STACK.map(([a, b, c]) => <tr key={a}><th scope="row">{a}</th><td><b>{b}</b><br />{c}</td></tr>)}</tbody></table>
        </div>
        <div>
          <h2>{API.reduce((n, a) => n + a[2], 0)} ways to ask</h2>
          <p>The API, grouped by what it looks after.</p>
          <ul className="api-bars">
            {API.map(([n, path, c], i) => (
              <li key={n}>
                <span>{n}<code>{path}</code></span>
                <motion.i initial={{ scaleX: 0 }} whileInView={{ scaleX: 1 }} viewport={{ once: true }} transition={{ delay: i * 0.03, duration: 0.6 }} style={{ width: `${(c / 15) * 100}%` }} />
                <b>{c}</b>
              </li>
            ))}
          </ul>
        </div>
      </section>
    </div>
  )
}
