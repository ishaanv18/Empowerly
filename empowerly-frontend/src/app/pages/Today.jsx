import { Link } from 'react-router-dom'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { dateTime, dayMonth, hourOf, hours, isoDay, parse, plural, time, weekday } from '../../lib/format'
import { Button, Empty, Load, Panel, Status, useAction } from '../../ui'
import DayLine, { useNow } from '../DayLine'

export default function Today() {
  const { user } = useAuth()
  const now = useNow()
  const h = hourOf(now)
  const today = useApi(() => api.attendance.today())
  const balance = useApi(() => api.leave.balance())
  const meetings = useApi(() => api.meetings.upcoming())
  const wall = useApi(() => api.wall.all())
  const team = useApi(() => api.team.view())
  const [run, busy] = useAction()
  const rec = today.data
  const working = rec?.status === 'CHECKED_IN'
  const done = rec && !working
  const elapsed = rec?.checkInTime ? ((rec.checkOutTime ? parse(rec.checkOutTime) : now) - parse(rec.checkInTime)) / 36e5 : 0

  const punch = async () => {
    const res = await run('punch', working ? api.attendance.checkOut : api.attendance.checkIn, working ? 'Checked out. See you tomorrow.' : 'Checked in. Have a good day.')
    if (res) today.setData(res)
    else today.reload()
  }
  return (
    <>
      <section className={`hello ${h < 5 || h >= 20 ? 'late-hour' : h < 10 ? 'dawn-hour' : h < 16 ? 'noon-hour' : 'dusk-hour'}`}>
        <div>
          <p>{weekday(now)}</p>
          <h1>Good {h < 12 ? 'morning' : h < 17 ? 'afternoon' : 'evening'}, {user.name.split(' ')[0]}</h1>
          {team.data?.manager && <p className="boss">You report to {team.data.manager}</p>}
        </div>
        <div className="punch-now">
          {today.error && !rec ? <p>{today.error.message}</p> : (
            <>
              <div>
                <strong>{rec?.status === 'LEAVE' ? 'On leave' : rec ? hours(Math.max(0, elapsed)) : time(now)}</strong>
                <span>{rec?.status === 'LEAVE' ? 'Approved for today' : working ? `Since ${time(rec.checkInTime)}${rec.isLate ? ', late' : ''}` : done ? `Out at ${time(rec.checkOutTime)}` : 'Not checked in yet'}</span>
              </div>
              {!done && <Button onClick={punch} busy={busy === 'punch' || today.loading}>{working ? 'Check out' : 'Check in'}</Button>}
            </>
          )}
        </div>
        <DayLine record={rec} />
      </section>
      {user.role !== 'EMPLOYEE' ? <Desk role={user.role} /> : <TeamDesk />}
      <News />
      <div className="cols">
        <Panel title="Leave left this year" action={<Link to="/app/leave">Apply for leave</Link>}>
          <Load of={balance}>{(b) => <LeaveSquares b={b} />}</Load>
        </Panel>
        <Panel title="Coming up" action={<Link to="/app/meetings">All meetings</Link>}>
          <Load of={meetings} empty={<Empty title="Nothing scheduled">Your next meeting will show here.</Empty>}>
            {(ms) => (
              <ul className="list">
                {[...ms].sort((a, b) => parse(a.scheduledTime) - parse(b.scheduledTime)).slice(0, 4).map((m) => (
                  <li key={m.id}><div><strong>{m.title}</strong><span>{dateTime(m.scheduledTime)}, {m.duration} min, with {m.hostName}</span></div><Link className="btn quiet small" to={`/app/room/${m.meetingLink}`}>Join</Link></li>
                ))}
              </ul>
            )}
          </Load>
        </Panel>
        <Panel title="On the wall" action={<Link to="/app/wall">Open the wall</Link>} className="span">
          <Load of={wall} empty={<Empty title="The wall is empty">Be the first to post some good news.</Empty>}>
            {(ps) => <ul className="wall-strip">{ps.slice(0, 3).map((p) => <li key={p.id}><p>{p.content}</p><span>{p.authorName}, {dayMonth(p.createdAt)}</span></li>)}</ul>}
          </Load>
        </Panel>
      </div>
    </>
  )
}

/** Announcements from the past week, the newest two. */
function News() {
  const all = useApi(() => api.announcements.all())
  const recent = (all.data || []).filter((a) => Date.now() - parse(a.createdAt) < 7 * 864e5).slice(0, 2)
  if (!recent.length) return null
  return (
    <Panel title="Announcements" action={<Link to="/app/announcements">All announcements</Link>}>
      <ul className="list news-strip">
        {recent.map((a) => <li key={a.id}><Link to={`/app/announcements?show=${a.id}`}><strong>{a.title}</strong><p>{a.text}</p><span>{a.authorName}, {dateTime(a.createdAt)}</span></Link></li>)}
      </ul>
    </Panel>
  )
}

export const LeaveSquares = ({ b }) => (
  <dl className="squares">
    {[['Casual', 'casual'], ['Sick', 'sick'], ['Paid', 'paid']].map(([l, k]) => {
      const total = b[`${k}LeaveTotal`]
      const left = Math.max(0, total - b[`${k}LeaveUsed`])
      return (
        <div key={k}>
          <dt>{l}</dt>
          <dd><strong>{left}</strong><span>of {total}</span></dd>
          <div aria-hidden="true">{Array.from({ length: total }, (_, i) => <i key={i} className={i < left ? 'lit' : ''} />)}</div>
        </div>
      )
    })}
  </dl>
)

/** Only shows for people with a team. */
function TeamDesk() {
  const team = useApi(() => api.team.view())
  const leaves = useApi(() => api.team.leave.all())
  const fixes = useApi(() => api.team.fixes())
  if (!team.data?.members.length) return null
  const count = (of) => of.data?.filter((x) => x.status === 'PENDING').length ?? '–'
  return <ul className="desk">{[[count(leaves), 'team leave requests waiting'], [count(fixes), 'team corrections waiting']].map(([n, l]) => <li key={l}><Link to="/app/team"><strong>{n}</strong><span>{l}</span></Link></li>)}</ul>
}

function Desk({ role }) {
  const leaves = useApi(() => api.leave.pending())
  const runs = useApi(() => api.payroll.all())
  const voices = useApi(() => api.feedback.stats())
  const stats = useApi(() => api.admin.stats())
  const all = useApi(() => api.attendance.all())
  const fixes = useApi(() => api.attendance.fixes())
  const waiting = runs.data?.filter((r) => r.status === (role === 'ADMIN' ? 'PENDING_APPROVAL' : 'DRAFT')).length
  const inToday = all.data?.filter((a) => a.date === isoDay() && a.status !== 'LEAVE')
  const items = [
    [stats.data && all.data ? `${new Set(inToday.map((a) => a.userEmail)).size} / ${stats.data.totalUsers}` : null, 'came in today', '/app/team-attendance'],
    [leaves.data?.length, 'leave requests waiting', '/app/leave-requests'],
    [fixes.data?.filter((c) => c.status === 'PENDING').length, 'corrections waiting', '/app/team-attendance?show=corrections'],
    [waiting, role === 'ADMIN' ? 'payroll runs to approve' : 'payroll drafts open', '/app/payroll'],
    [voices.data?.pending, 'feedback notes unread', '/app/feedback-inbox'],
  ]
  return <ul className="desk">{items.map(([n, l, to]) => <li key={l}><Link to={to}><strong>{n ?? '–'}</strong><span>{l}</span></Link></li>)}</ul>
}
