import { useState } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import { Heart, Minus, Plus } from 'lucide-react'
import { Button, Status, Tabs } from '../ui'
import { clock, hours, money } from '../lib/format'

const Range = ({ label, value, show, ...p }) => (
  <label className="range">
    <span>{label}<output>{show}</output></span>
    <input type="range" value={value} style={{ '--at': `${((value - p.min) / (p.max - p.min)) * 100}%` }} {...p} />
  </label>
)

/** Same rules as Attendance.java: late after 10:00, half day under 4 hours, overtime past 8. */
export function PunchDemo({ you, setYou, log }) {
  const [at, setAt] = useState(9.25)
  const [out, setOut] = useState(18)
  const worked = out - at
  const verdict = worked < 4 ? 'HALF_DAY' : at > 10 ? 'LATE' : 'PRESENT'
  return (
    <div className="demo punch">
      <Range label="Arrive" min={8} max={13} step={0.25} value={at} show={clock(at)} onChange={(e) => setAt(+e.target.value)} />
      <Range label="Go home" min={14} max={22} step={0.25} value={out} show={clock(out)} onChange={(e) => setOut(+e.target.value)} />
      <dl>
        <div><dt>Recorded as</dt><dd><Status value={verdict} /></dd></div>
        <div><dt>Worked</dt><dd>{hours(worked)}</dd></div>
        <div><dt>Overtime</dt><dd>{worked > 8 ? hours(worked - 8) : 'None'}</dd></div>
      </dl>
      <Button onClick={() => { setYou(!you); log(you ? 'Check out' : 'Check in', `Visitor checked ${you ? 'out' : 'in'}${!you && at > 10 ? ' (late)' : ''}`) }}>
        {you ? 'Check out' : 'Check in and light your window'}
      </Button>
    </div>
  )
}

const TALK = [
  ['them', 'Is the build ready for the 10:30?'],
  ['me', 'Two minutes. Deploying now.'],
  ['them', 'I’ll open the meeting room.'],
  ['me', 'Joining.'],
]
export function TalkDemo() {
  return (
    <div className="demo talk">
      {TALK.map(([who, text], i) => (
        <motion.p key={text} className={who} initial={{ opacity: 0, x: who === 'me' ? 40 : -40 }} whileInView={{ opacity: 1, x: 0 }} viewport={{ once: true, amount: 0.8 }} transition={{ delay: i * 0.35, type: 'spring', stiffness: 260, damping: 24 }}>
          {text}
        </motion.p>
      ))}
    </div>
  )
}

const KINDS = [['Casual', 10], ['Sick', 7], ['Paid', 5]]
export function LeaveDemo({ log }) {
  const [kind, setKind] = useState('Casual')
  const [days, setDays] = useState(3)
  const total = KINDS.find(([k]) => k === kind)[1]
  const over = days > total
  return (
    <div className="demo">
      <Tabs value={kind} onChange={setKind} options={KINDS.map(([k]) => [k, k])} />
      <div className="stepper">
        <button type="button" className="icon-btn" aria-label="One day fewer" onClick={() => setDays(Math.max(1, days - 1))}><Minus size={18} /></button>
        <output>{days} {days === 1 ? 'day' : 'days'}</output>
        <button type="button" className="icon-btn" aria-label="One day more" onClick={() => setDays(Math.min(14, days + 1))}><Plus size={18} /></button>
      </div>
      <div className="day-squares" aria-hidden="true">
        {Array.from({ length: Math.max(total, days) }, (_, i) => <motion.i key={i} layout className={i >= total ? 'over' : i < days ? 'used' : ''} />)}
      </div>
      <p>{over ? `That is more than the ${total} days in your balance, so the whole request is marked unpaid.` : `${total - days} of ${total} ${kind.toLowerCase()} days would be left this year.`}</p>
      <Button onClick={() => log('Leave apply', `Visitor asked for ${days} ${kind.toLowerCase()} ${days === 1 ? 'day' : 'days'}${over ? ', unpaid' : ''}`)}>Send to HR</Button>
    </div>
  )
}

/** calculateFinalScore in PerformanceReviewService: 40% self, 60% HR. */
export function ScoreDemo() {
  const [self, setSelf] = useState(4.4)
  const [hr, setHr] = useState(3.8)
  const score = self * 0.4 + hr * 0.6
  return (
    <div className="demo">
      <Range label="Your own rating" min={1} max={5} step={0.2} value={self} show={self.toFixed(1)} onChange={(e) => setSelf(+e.target.value)} />
      <Range label="HR’s rating" min={1} max={5} step={0.2} value={hr} show={hr.toFixed(1)} onChange={(e) => setHr(+e.target.value)} />
      <div className="score">
        <strong>{score.toFixed(2)}</strong>
        <div className="split" aria-hidden="true"><i style={{ flexGrow: self * 0.4 }} /><i style={{ flexGrow: hr * 0.6 }} /><u style={{ flexGrow: 5 - score }} /></div>
        <span>out of 5. Your view counts for 40%, HR’s for 60%.</span>
      </div>
    </div>
  )
}

/** calculateSalary in PayrollService: tax on gross, provident fund on basic. */
export function PayDemo() {
  const [basic, setBasic] = useState(60000)
  const [tax, setTax] = useState(10)
  const allowances = 18000
  const gross = basic + allowances
  const taxed = (gross * tax) / 100
  const pf = basic * 0.12
  const net = gross - taxed - pf
  return (
    <div className="demo">
      <Range label="Basic salary" min={20000} max={150000} step={5000} value={basic} show={money(basic)} onChange={(e) => setBasic(+e.target.value)} />
      <Range label="Tax" min={0} max={30} step={1} value={tax} show={`${tax}%`} onChange={(e) => setTax(+e.target.value)} />
      <div className="pay-bar" aria-hidden="true"><i style={{ flexGrow: net }} /><i style={{ flexGrow: taxed }} /><i style={{ flexGrow: pf }} /></div>
      <dl>
        <div><dt>Gross, with {money(allowances)} allowances</dt><dd>{money(gross)}</dd></div>
        <div><dt>Tax</dt><dd>{money(taxed)}</dd></div>
        <div><dt>Provident fund, 12% of basic</dt><dd>{money(pf)}</dd></div>
        <div className="net"><dt>Take home</dt><dd>{money(net)}</dd></div>
      </dl>
    </div>
  )
}

export function GrowDemo({ log }) {
  const [tab, setTab] = useState('wall')
  const [liked, setLiked] = useState(false)
  const [token, setToken] = useState('')
  return (
    <div className="demo grow">
      <Tabs value={tab} onChange={setTab} options={[['wall', 'Wall'], ['skills', 'Skills'], ['voice', 'Feedback']]} />
      <AnimatePresence mode="wait">
        <motion.div key={tab} initial={{ opacity: 0, y: 10 }} animate={{ opacity: 1, y: 0 }} exit={{ opacity: 0 }} transition={{ duration: 0.18 }}>
          {tab === 'wall' && (
            <>
              <p className="big">“Shipped the new onboarding flow. Thank you, DevOps, for the midnight rollback.”</p>
              <Button kind="quiet" small aria-pressed={liked} onClick={() => setLiked(!liked)}><Heart size={16} fill={liked ? 'currentColor' : 'none'} />{liked ? 13 : 12}</Button>
            </>
          )}
          {tab === 'skills' && (
            <>
              <p>The assistant reads your role and department, then suggests five to seven skills with free courses for them.</p>
              <ul className="ticks"><li className="done">Container networking</li><li>Infrastructure as code</li><li>Incident writing</li></ul>
            </>
          )}
          {tab === 'voice' && (
            <>
              <p>Feedback carries no name. You get a code, and use it later to read HR’s private reply.</p>
              {token ? <output className="token">{token}</output> : (
                <Button onClick={() => { setToken(Array.from(crypto.getRandomValues(new Uint8Array(8)), (b) => b.toString(16).padStart(2, '0')).join('').toUpperCase()); log('Feedback', 'Anonymous feedback received') }}>Send something anonymous</Button>
              )}
            </>
          )}
        </motion.div>
      </AnimatePresence>
    </div>
  )
}

export function AuditDemo({ entries }) {
  return (
    <div className="demo audit">
      <ol>
        <AnimatePresence initial={false}>
          {entries.map((e) => (
            <motion.li key={e.id} layout initial={{ opacity: 0, x: -20 }} animate={{ opacity: 1, x: 0 }}>
              <time>{e.at}</time><b>{e.action}</b><span>{e.text}</span>
            </motion.li>
          ))}
        </AnimatePresence>
      </ol>
      <p>{entries.length > 3 ? 'The top lines are yours, from this page.' : 'Try the demos above and your own actions appear here.'}</p>
    </div>
  )
}
