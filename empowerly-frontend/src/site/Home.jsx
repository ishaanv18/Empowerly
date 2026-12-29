import { useCallback, useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { motion, useInView, useMotionValue, useMotionValueEvent, useScroll, useTransform, interpolate } from 'motion/react'
import Building from './Building'
import WhatsNew from './WhatsNew'
import { AuditDemo, GrowDemo, LeaveDemo, PayDemo, PunchDemo, ScoreDemo, TalkDemo } from './demos'
import { clock, time } from '../lib/format'

const HOURS = [8, 9, 10.5, 13, 15, 17, 19, 21.5, 24]
const SKY = ['#F9BFCB', '#FFD5BD', '#BDE3FF', '#FFD23F', '#FFB347', '#FF8A5B', '#EC7CA0', '#3F3697', '#0E1030']

function Stretch({ as: Tag = 'h2', children }) {
  const ref = useRef(null)
  const seen = useInView(ref, { once: true, amount: 0.6 })
  return <Tag ref={ref} className={`stretch ${seen ? 'awake' : ''}`}>{children}</Tag>
}

const Chapter = ({ hour, title, children, demo }) => (
  <section className="chapter">
    <time>{clock(hour)}</time>
    <Stretch>{title}</Stretch>
    <p>{children}</p>
    {demo}
  </section>
)

export default function Home() {
  const day = useRef(null)
  const stops = useRef(HOURS.map((_, i) => i * 800))
  const { scrollY } = useScroll()
  const hour = useMotionValue(8)
  const [now, setNow] = useState(8)
  const [you, setYou] = useState(false)
  const [mine, setMine] = useState([])

  const sync = useCallback((y) => hour.set(interpolate(stops.current, HOURS)(y)), [hour])
  // Each chapter owns an hour. Measure where chapters really sit so the clock is right at any screen size.
  useEffect(() => {
    const measure = () => {
      const parts = [...day.current.querySelectorAll('.chapter')]
      let last = -1
      stops.current = parts.map((el, i) => {
        const r = el.getBoundingClientRect()
        const y = i === 0 ? 0 : r.top + window.scrollY + r.height / 2 - window.innerHeight / 2
        return (last = Math.max(last + 1, y))
      })
      sync(window.scrollY)
    }
    const ro = new ResizeObserver(measure)
    ro.observe(day.current)
    window.addEventListener('resize', measure)
    return () => { ro.disconnect(); window.removeEventListener('resize', measure) }
  }, [sync])
  useMotionValueEvent(scrollY, 'change', sync)
  useMotionValueEvent(hour, 'change', (h) => setNow(Math.round(h * 12) / 12))

  const sky = useTransform(hour, HOURS, SKY)
  const sunX = useTransform(hour, [8, 13, 19.4, 20.2, 21.5, 24], ['46vw', '40vw', '30vw', '44vw', '46vw', '40vw'])
  const sunY = useTransform(hour, [8, 10.5, 13, 17, 19.6, 20.2, 21.5, 24], ['58vh', '22vh', '6vh', '34vh', '110vh', '110vh', '12vh', '8vh'])
  const sunSize = useTransform(hour, [19.7, 20.1], [1, 0.34])
  const sunFill = useTransform(hour, [8, 9, 10.5, 13, 17, 19, 19.9, 20.1], ['#FF7F5C', '#FFA05C', '#FFF1B0', '#FFF6D0', '#FFD23F', '#FFC65C', '#FFC65C', '#ECE8FF'])
  const dark = now > 20.1

  const log = useCallback((action, text) => {
    setMine((m) => [{ id: Date.now() + Math.random(), at: time(new Date()), action, text }, ...m].slice(0, 4))
  }, [])
  const entries = [
    ...mine,
    { id: 'a', at: '17:42', action: 'Payroll approve', text: 'November payroll approved' },
    { id: 'b', at: '13:08', action: 'Leave approve', text: 'Leave approved for a colleague' },
    { id: 'c', at: '10:31', action: 'Meeting join', text: 'Joined meeting: Sprint planning' },
  ]

  return (
    <>
      <div className={`day ${dark ? 'after-dark' : ''}`} ref={day}>
        <motion.div className="sky" style={{ backgroundColor: sky }} aria-hidden="true">
          <motion.div className="sun" style={{ x: sunX, y: sunY, scale: sunSize, backgroundColor: sunFill }} />
        </motion.div>
        <div className="street"><Building hour={now} you={you && now < 24} /></div>
        <div className="day-clock" aria-hidden="true">
          <span>{clock(Math.min(now, 23.983))}</span>
          <div><motion.i style={{ scaleX: useTransform(hour, [8, 24], [0, 1]) }} /></div>
        </div>

        <div className="chapters">
          <section className="chapter hero">
            <h1 className="wake"><span>The whole</span> <span>working day,</span> <span>one place.</span></h1>
            <p>Empowerly runs a company’s people side: attendance, leave, pay, reviews, chat and meetings. Scroll through one day to see all of it.</p>
            <div className="actions">
              <Link to="/signup" className="btn primary">Create account</Link>
              <Link to="/features" className="btn quiet">See every feature</Link>
            </div>
            <Link to="/#new" className="new-link">New: team leads and attendance corrections</Link>
          </section>

          <Chapter hour={9} title="People arrive" demo={<PunchDemo you={you} setYou={setYou} log={log} />}>
            One button starts the day and one ends it. Hours, overtime and lateness are worked out from there. Move the times to see how a day gets recorded.
          </Chapter>
          <Chapter hour={10.5} title="They talk" demo={<TalkDemo />}>
            Message any colleague, then schedule a video call with them. Calls run browser to browser, with camera, microphone and screen sharing.
          </Chapter>
          <Chapter hour={13} title="They need a break" demo={<LeaveDemo log={log} />}>
            Everyone starts the year with casual, sick and paid days, and HR sets how many. A request goes to HR or your manager, who approve it or decline it with a reason.
          </Chapter>
          <Chapter hour={15} title="They look back" demo={<ScoreDemo />}>
            HR opens a review cycle with a deadline. You rate yourself and write about your wins and goals. HR adds its view, and both make the final score.
          </Chapter>
          <Chapter hour={17} title="They get paid" demo={<PayDemo />}>
            HR prepares the month, an admin approves it, and payslips appear for everyone on the run. Reject it, and the reason goes back to HR.
          </Chapter>
          <Chapter hour={19} title="They grow" demo={<GrowDemo log={log} />}>
            A wall for good news, a learning plan suggested by AI, and a way to tell HR something without signing it.
          </Chapter>
          <Chapter hour={21.5} title="It all leaves a trail" demo={<AuditDemo entries={entries} />}>
            Sign-ins, approvals and changes are written to an audit log that HR and admins can search.
          </Chapter>
          <section className="chapter last">
            <time>24:00</time>
            <Stretch>The last light goes out</Stretch>
            <p>Forgot to check out? At midnight Empowerly closes every open day, so tomorrow starts clean.</p>
            <div className="actions">
              <Link to="/signup" className="btn sun-btn">Create account</Link>
              <Link to="/signin" className="btn quiet">Sign in</Link>
            </div>
          </section>
        </div>
      </div>

      <WhatsNew />

      <section className="roles">
        <h2>Three kinds of key</h2>
        <p>Everyone starts as an employee. An admin decides who works as HR or admin.</p>
        <div className="role-grid">
          {[
            ['Employee', 'Runs their own day.', ['Check in and out', 'Apply for leave and track the balance', 'Read payslips and submit self-reviews', 'Chat, meet, post and learn', 'Send anonymous feedback', 'Lock the account with two-step sign-in']],
            ['HR', 'Everything an employee has, and the team’s day.', ['Approve or decline leave', 'Set salaries and prepare payroll', 'Run review cycles and score reviews', 'Write offer and appointment letters', 'Answer feedback']],
            ['Admin', 'Oversight of the whole building.', ['Approve or reject payroll', 'Set each person’s role and remove accounts', 'Reset two-step sign-in for someone who lost their phone', 'Search the audit log', 'Work through security alerts', 'Read contact messages']],
          ].map(([name, line, can]) => (
            <article key={name}>
              <h3>{name}</h3>
              <p>{line}</p>
              <ul>{can.map((c) => <li key={c}>{c}</li>)}</ul>
            </article>
          ))}
        </div>
      </section>
    </>
  )
}
