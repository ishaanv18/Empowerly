import { useRef } from 'react'
import { Link } from 'react-router-dom'
import { useInView } from 'motion/react'

const NEWS = [
  { name: 'Your manager can say yes', text: 'Managers now answer leave and attendance corrections for the people who report to them, on their own My team page. HR and admins still can too.', to: '/features#leave', link: 'About leave' },
  { name: 'Forgot to check in?', text: 'Send the right times for any of the past 60 days. Once they’re approved, your hours are worked out again.', to: '/features#attendance', link: 'About corrections' },
  { name: 'Payslips you can keep', text: 'Download any payslip as a PDF. An email tells you when a new one is ready, and leaves the amounts out.', to: '/features#payroll', link: 'About payslips' },
  { name: 'Leave answers in your inbox', text: 'When your request is approved or declined, you get an email with the dates and any remark.', to: '/features#leave', link: 'How answers work' },
  { name: 'A calendar that knows your weekends', text: 'HR sets the weekly days off, even just the 2nd and 4th Saturday, and adds holidays. Days off inside your leave no longer use up your balance.', to: '/features#leave', link: 'How leave counts days' },
  { name: 'Letters worth opening', text: 'Offer and appointment letters have a new design, duties that match the department and room for both people to sign.', to: '/features#documents', link: 'About letters' },
  { name: 'A second lock on your account', text: 'Two-step sign-in asks for a code from a free app on your phone, so a stolen password isn’t enough.', to: '/app/account', link: 'Turn it on' },
  { name: 'Forgot your password?', text: 'Get a code by email and choose a new one. It works for 10 minutes, and every device is signed out.', to: '/forgot', link: 'Reset a password' },
]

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

// An example month, January 2027: it starts on a Friday, and the 26th is Republic Day
const SPECIAL = { 13: 'half', 20: 'leave', 21: 'leave', 26: 'holiday' }
const MONTH = Array.from({ length: 31 }, (_, i) => ({ day: i + 1, kind: SPECIAL[i + 1] || ((i + 4) % 7 > 4 ? 'off' : 'in') }))
const KEY = [['in', 'Present', 17], ['half', 'Half day', 1], ['leave', 'Paid leave', 2], ['holiday', 'Holiday', 1]]

/** Windows light up day by day, the way payroll counts a month. */
function MonthDemo() {
  return (
    <figure className="month-demo">
      <div aria-hidden="true">
        {MONTH.map(({ day, kind }) => <i key={day} className={kind} style={{ '--n': day, ...(day === 1 && { gridColumn: 5 }) }}>{day}</i>)}
      </div>
      <figcaption>
        <strong>20 working days in this example</strong>
        <ul>{KEY.map(([kind, label, n]) => <li key={kind}><i className={kind} aria-hidden="true" />{label}: {n}</li>)}</ul>
      </figcaption>
    </figure>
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
            <h3>Payroll that counts your real days</h3>
            <p>Each payslip now starts from your check-ins and approved leave, checked against your company’s days off and holidays. If a working day has no record, HR is told, and pay isn’t cut for it automatically.</p>
            <Link to="/features#payroll">See how payroll works</Link>
          </div>
          <MonthDemo />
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
