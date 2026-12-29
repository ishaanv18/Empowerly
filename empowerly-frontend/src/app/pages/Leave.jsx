import { useState } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { date, dayMonth, isoDay, plural, weekday, words, workingDays } from '../../lib/format'
import { Area, Avatar, Button, Empty, Field, Load, Modal, PageHead, Panel, Select, Status, Table, Tabs, useAction, useConfirm } from '../../ui'
import { LeaveSquares } from './Today'

const KEY = { CASUAL_LEAVE: 'casual', SICK_LEAVE: 'sick', PAID_LEAVE: 'paid' }
const blank = { leaveType: 'CASUAL_LEAVE', startDate: '', endDate: '', reason: '' }

export function MyLeave() {
  const year = +isoDay().slice(0, 4)
  const balance = useApi(() => api.leave.balance())
  const next = useApi(() => api.leave.balance(year + 1))
  const mine = useApi(() => api.leave.mine())
  const team = useApi(() => api.team.view())
  const cal = useApi(() => api.calendar.view())
  const holidays = (cal.data?.holidays || []).filter((h) => h.date >= isoDay()).slice(0, 5)
  const [open, setOpen] = useState(false)
  const [f, setF] = useState(blank)
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const set = (k) => ({ value: f[k], required: true, onChange: (e) => setF({ ...f, [k]: e.target.value }) })
  const chosen = cal.data && f.startDate && f.endDate >= f.startDate
  const days = chosen ? workingDays(cal.data, f.startDate, f.endDate) : 0
  // Each day counts against the year it falls in
  const years = chosen && f.startDate >= '2020' ? [...new Set([+f.startDate.slice(0, 4), +f.endDate.slice(0, 4)])] : []
  const balances = useApi(() => Promise.all(years.map((y) => api.leave.balance(y))), [years.join()])
  const k = KEY[f.leaveType]
  const parts = balances.data?.length === years.length ? years.map((y, i) => {
    const b = balances.data[i]
    const need = workingDays(cal.data, f.startDate > `${y}-01-01` ? f.startDate : `${y}-01-01`, f.endDate < `${y}-12-31` ? f.endDate : `${y}-12-31`)
    return { y, need, left: Math.max(0, b[`${k}LeaveTotal`] - b[`${k}LeaveUsed`]) }
  }).filter((p) => p.need) : []
  const short = parts.find((p) => p.need > p.left)

  const showNext = isoDay().slice(5, 7) >= '10' || mine.data?.some((l) => l.status !== 'REJECTED' && l.endDate >= `${year + 1}`)

  const apply = async (e) => {
    e.preventDefault()
    if (await run('apply', () => api.leave.apply(f), 'Request sent.')) { setOpen(false); setF(blank); mine.reload(); next.reload() }
  }
  const withdraw = async (l) => {
    if (!(await ask({ title: 'Withdraw this request?', body: `${words(l.leaveType)}, ${dayMonth(l.startDate)} to ${dayMonth(l.endDate)}.`, label: 'Withdraw request', danger: true }))) return
    if (await run(l.id, () => api.leave.revoke(l.id), 'Request withdrawn.')) mine.reload()
  }
  return (
    <>
      <PageHead title="Leave" note={team.data && (team.data.manager ? `You report to ${team.data.manager}, who can answer your requests. HR and admins can too.` : 'You have no manager set, so HR or an admin answers your requests.')}><Button onClick={() => setOpen(true)}>Apply for leave</Button></PageHead>
      <div className="cols">
        <Panel title={`Left in ${year}`}><Load of={balance}>{(b) => <LeaveSquares b={b} />}</Load></Panel>
        {showNext && <Panel title={`Left in ${year + 1}`}><Load of={next}>{(b) => <LeaveSquares b={b} />}</Load></Panel>}
      </div>
      {holidays.length > 0 && <Panel title="Next holidays"><Table head={['Day', 'Holiday']} rows={holidays.map((h) => ({ key: h.date, cells: [weekday(h.date), <strong>{h.name}</strong>] }))} /></Panel>}
      <Panel title="Your requests">
        <Load of={mine} empty={<Empty title="No requests yet">When you apply, you can follow the answer here.</Empty>}>
          {(ls) => <Table head={['Type', 'From', 'To', 'Days', 'Answer', 'Remark', '']} rows={ls.map((l) => ({ key: l.id, cells: [<>{words(l.leaveType)}{l.isUnpaid && ', unpaid'}</>, date(l.startDate), date(l.endDate), l.numberOfDays, <Status value={l.status} />, l.hrRemarks?.trim() || '–', l.status === 'PENDING' && <Button small kind="quiet" busy={busy === l.id} onClick={() => withdraw(l)}>Withdraw</Button>] }))} />}
        </Load>
      </Panel>
      <Modal open={open} onClose={() => setOpen(false)} title="Apply for leave">
        <form onSubmit={apply}>
          <Select label="Type" options={['CASUAL_LEAVE', 'SICK_LEAVE', 'PAID_LEAVE']} {...set('leaveType')} />
          <div className="row">
            <Field label="First day" type="date" {...set('startDate')} onChange={(e) => setF({ ...f, startDate: e.target.value, endDate: f.endDate < e.target.value ? e.target.value : f.endDate })} />
            <Field label="Last day" type="date" min={f.startDate || isoDay()} {...set('endDate')} />
          </div>
          <Area label="Reason" rows={3} {...set('reason')} />
          {parts.length > 0 && <p className={short ? 'form-error' : ''}>{short ? `${plural(short.need, 'day')} in ${short.y} is more than the ${short.left} you have left for that year, so all of this request will be unpaid.${parts.length > 1 ? ' Send a separate request for each year to keep the rest paid.' : ''}` : `${parts.map((p) => `${plural(p.need, 'day')} in ${p.y}, leaving ${p.left - p.need}`).join('. ')}. Days off and holidays aren’t counted.`}</p>}
          {chosen && days === 0 && <p className="form-error">Those are already days off, so you don’t need leave.</p>}
          <Button type="submit" busy={busy === 'apply'}>Send request</Button>
        </form>
      </Modal>
      {confirm}
    </>
  )
}

export function LeaveRequests() {
  const all = useApi(() => api.leave.all(), [], { every: 60000 })
  return <><PageHead title="Leave requests" /><LeaveAnswers all={all} via={api.leave} /></>
}

/** `via` is who is answering: api.leave for HR and admins, api.team.leave for a manager. */
export function LeaveAnswers({ all, via }) {
  const [tab, setTab] = useState('PENDING')
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const answer = async (l, yes) => {
    const note = await ask({ title: yes ? `Approve leave for ${l.userName}?` : `Decline leave for ${l.userName}?`, body: `${words(l.leaveType)}, ${plural(l.numberOfDays, 'day')} from ${dayMonth(l.startDate)}.`, note: yes ? 'Remark (optional)' : 'Reason', required: !yes, label: yes ? 'Approve leave' : 'Decline leave', danger: !yes })
    if (note === false) return
    if (await run(l.id, () => (yes ? via.approve : via.reject)(l.id, note.trim() || (yes ? '' : 'No reason given')), yes ? (r) => (l.isUnpaid && r?.isUnpaid === false ? 'Leave approved. It fits their balance now, so it’s paid.' : 'Leave approved.') : 'Leave declined.')) all.reload()
  }
  const pending = all.data?.filter((l) => l.status === 'PENDING').length
  return (
    <>
      <Tabs value={tab} onChange={setTab} options={[['PENDING', 'Waiting', pending], ['APPROVED', 'Approved'], ['REJECTED', 'Declined']]} />
      <Load of={all}>
        {(ls) => {
          const rows = ls.filter((l) => l.status === tab).sort((a, b) => (tab === 'PENDING' ? 1 : -1) * String(a.createdAt).localeCompare(String(b.createdAt)))
          return rows.length ? (
            <ul className="requests">
              {rows.map((l) => (
                <li key={l.id}>
                  <Avatar name={l.userName || '?'} />
                  <div>
                    <strong>{l.userName || 'Deleted account'}</strong>
                    <span>{words(l.leaveType)}{l.isUnpaid && ', unpaid'}. {date(l.startDate)} to {date(l.endDate)}, {plural(l.numberOfDays, 'day')}</span>
                    <p>{l.reason}</p>
                    {tab === 'PENDING' && <Link to={`/app/team-calendar?month=${l.startDate.slice(0, 7)}`}>See who else is away</Link>}
                    {l.hrRemarks?.trim() && <p>{l.approvedBy}: {l.hrRemarks}</p>}
                  </div>
                  {tab === 'PENDING' && <div className="actions"><Button small kind="quiet" disabled={busy === l.id} onClick={() => answer(l, false)}>Decline</Button><Button small busy={busy === l.id} onClick={() => answer(l, true)}>Approve</Button></div>}
                </li>
              ))}
            </ul>
          ) : <Empty title={tab === 'PENDING' ? 'All answered' : 'Nothing here yet'}>{tab === 'PENDING' && 'New requests show up here.'}</Empty>
        }}
      </Load>
      {confirm}
    </>
  )
}
