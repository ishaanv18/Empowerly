import { useMemo, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { ChevronLeft, ChevronRight, Download } from 'lucide-react'
import { api } from '../../lib/api'
import { useAuth } from '../../lib/providers'
import { useApi } from '../../lib/useApi'
import { date, dayMonth, downloadCsv, hours, isoDay, monthName, parse, time, words } from '../../lib/format'
import { Area, Avatar, Button, Empty, Field, Load, Modal, PageHead, Panel, Select, Status, Table, Tabs, useAction, useConfirm } from '../../ui'

const label = (a) => (a.status === 'CHECKED_IN' ? 'CHECKED_IN' : a.attendanceStatus)

const span = (c) => `${time(c.checkInTime)} to ${time(c.checkOutTime)}`
const daysAgo = (n) => { const d = new Date(); d.setDate(d.getDate() - n); return isoDay(d) }
const hhmm = (t) => (t ? String(t).slice(11, 16) : '')
const blank = { date: '', checkIn: '', checkOut: '', reason: '' }

export function MyAttendance() {
  const fixes = useApi(() => api.attendance.myFixes())
  const [form, setForm] = useState(null)
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const f = form || blank
  const set = (k) => ({ value: f[k], required: true, onChange: (e) => setForm({ ...f, [k]: e.target.value }) })
  const send = async (e) => {
    e.preventDefault()
    if (await run('fix', () => api.attendance.askFix(f), 'Request sent.')) { setForm(null); fixes.reload() }
  }
  const withdraw = async (c) => {
    if (!(await ask({ title: 'Withdraw this request?', body: `${dayMonth(c.date)}, ${span(c)}.`, label: 'Withdraw request', danger: true }))) return
    if (await run(c.id, () => api.attendance.withdrawFix(c.id), 'Request withdrawn.')) fixes.reload()
  }
  const canFix = (r) => r.status !== 'LEAVE' && r.date < isoDay() && r.date >= daysAgo(60)
  const t = new Date()
  const [[y, m], go] = useState([t.getFullYear(), t.getMonth() + 1])
  const stats = useApi(() => api.attendance.month(y, m), [y, m])
  const move = (d) => { const n = new Date(y, m - 1 + d, 1); go([n.getFullYear(), n.getMonth() + 1]) }
  const last = y === t.getFullYear() && m === t.getMonth() + 1
  return (
    <>
      <PageHead title="Attendance">
        <button type="button" className="icon-btn" aria-label="Previous month" onClick={() => move(-1)}><ChevronLeft /></button>
        <strong className="month">{monthName(m, y)}</strong>
        <button type="button" className="icon-btn" aria-label="Next month" disabled={last} onClick={() => move(1)}><ChevronRight /></button>
        <Button onClick={() => setForm(blank)}>Correct a day</Button>
      </PageHead>
      <Load of={stats}>
        {(s) => {
          const recs = s.attendanceRecords
          const by = Object.fromEntries(recs.map((r) => [r.date, r]))
          const n = new Date(y, m, 0).getDate()
          const lead = (new Date(y, m - 1, 1).getDay() + 6) % 7
          return (
            <>
              <dl className="figures">
                {[[s.totalPresentDays, 'days on time'], [s.totalLateDays, 'late'], [s.totalHalfDays, 'half days'], [hours(s.totalWorkingHours), 'worked'], [hours(s.totalOvertimeHours), 'overtime']].map(([v, l]) => <div key={l}><dt>{v}</dt><dd>{l}</dd></div>)}
              </dl>
              <Panel title="The month in windows">
                <div className="cal">
                  {['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].map((d) => <b key={d}>{d}</b>)}
                  {Array.from({ length: lead }, (_, i) => <span key={`x${i}`} />)}
                  {Array.from({ length: n }, (_, i) => {
                    const key = isoDay(new Date(y, m - 1, i + 1))
                    const r = by[key]
                    return (
                      <div key={key} className={`${r ? (r.attendanceStatus || '').toLowerCase() : ''} ${key === isoDay() ? 'now' : ''}`}>
                        <em>{i + 1}</em>{r && <span>{r.attendanceStatus === 'LEAVE' ? 'Leave' : r.totalWorkHours ? hours(r.totalWorkHours) : time(r.checkInTime)}</span>}
                      </div>
                    )
                  })}
                </div>
                <p className="key"><i className="present" />On time<i className="late" />Late<i className="half_day" />Half day<i className="leave" />Leave</p>
              </Panel>
              {fixes.data?.length > 0 && (
                <Panel title="Your corrections">
                  <Table head={['Day', 'Times asked for', 'Reason', 'Answer', 'Remark', '']} rows={fixes.data.map((c) => ({ key: c.id, cells: [date(c.date), span(c), c.reason, <Status value={c.status} />, c.remark || '–', c.status === 'PENDING' && <Button small kind="quiet" busy={busy === c.id} onClick={() => withdraw(c)}>Withdraw</Button>] }))} />
                </Panel>
              )}
              {recs.length > 0 && (
                <Panel title="Day by day">
                  <Table head={['Date', 'In', 'Out', 'Worked', 'Recorded as', '']} rows={[...recs].reverse().map((r) => ({ key: r.id, cells: [date(r.date), time(r.checkInTime), time(r.checkOutTime), hours(r.totalWorkHours), <Status value={label(r)} />, canFix(r) && <Button small kind="quiet" aria-label={`Correct ${date(r.date)}`} onClick={() => setForm({ date: r.date, checkIn: hhmm(r.checkInTime), checkOut: hhmm(r.checkOutTime), reason: '' })}>Correct</Button>] }))} />
                </Panel>
              )}
            </>
          )
        }}
      </Load>
      <Modal open={!!form} onClose={() => setForm(null)} title="Correct a day">
        <form onSubmit={send}>
          <p>Forgot to check in or out? Send the right times. Nothing changes until HR or your manager approves.</p>
          <Field label="Day" type="date" min={daysAgo(60)} max={daysAgo(1)} hint="Up to 60 days back" {...set('date')} />
          <div className="row">
            <Field label="Checked in" type="time" {...set('checkIn')} />
            <Field label="Checked out" type="time" {...set('checkOut')} />
          </div>
          <Area label="Reason" rows={3} maxLength={500} {...set('reason')} />
          {f.checkIn && f.checkOut && f.checkOut <= f.checkIn && <p className="form-error">Check-out has to be after check-in.</p>}
          <Button type="submit" busy={busy === 'fix'}>Send request</Button>
        </form>
      </Modal>
      {confirm}
    </>
  )
}

export function Corrections({ all, onChange, via = api.attendance.answerFix, team }) {
  const { user } = useAuth()
  const [tab, setTab] = useState('PENDING')
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const answer = async (c, yes) => {
    const note = await ask({ title: yes ? `Approve this correction for ${c.userName}?` : `Decline this correction for ${c.userName}?`, body: yes ? `${dayMonth(c.date)} will be recorded as ${span(c)}. ${team ? 'If that month’s payroll is already being prepared, tell HR about the change.' : 'If that month’s payroll is already filled, use Fill again to count it.'}` : `${dayMonth(c.date)}, ${span(c)}. Their record stays as it is.`, note: yes ? 'Remark (optional)' : 'Reason', required: !yes, label: yes ? 'Approve correction' : 'Decline correction', danger: !yes })
    if (note === false) return
    if (await run(c.id, () => via(c.id, yes, note.trim() || (yes ? '' : 'No reason given')), yes ? 'Attendance updated.' : 'Correction declined.')) onChange()
  }
  return (
    <>
      <Tabs value={tab} onChange={setTab} options={[['PENDING', 'Waiting'], ['APPROVED', 'Approved'], ['REJECTED', 'Declined']]} />
      <Load of={all}>
        {(cs) => {
          const rows = cs.filter((c) => c.status === tab)
          return rows.length ? (
            <ul className="requests">
              {rows.map((c) => (
                <li key={c.id}>
                  <Avatar name={c.userName} />
                  <div>
                    <strong>{c.userName}</strong>
                    <span>{date(c.date)}, {span(c)}</span>
                    <p>{c.reason}</p>
                    {c.answeredBy && <p>{c.answeredBy}{c.remark ? `: ${c.remark}` : ' answered'}</p>}
                    {tab === 'PENDING' && c.userId === user.id && <p>Someone else in HR or an admin has to answer your own request.</p>}
                  </div>
                  {tab === 'PENDING' && c.userId !== user.id && <div className="actions"><Button small kind="quiet" disabled={busy === c.id} onClick={() => answer(c, false)}>Decline</Button><Button small busy={busy === c.id} onClick={() => answer(c, true)}>Approve</Button></div>}
                </li>
              ))}
            </ul>
          ) : <Empty title={tab === 'PENDING' ? 'All answered' : 'Nothing here yet'}>{tab === 'PENDING' && 'New corrections show up here.'}</Empty>
        }}
      </Load>
      {confirm}
    </>
  )
}

export function TeamAttendance() {
  const [params, setParams] = useSearchParams()
  const show = params.get('show') === 'corrections' ? 'corrections' : 'records'
  const fixes = useApi(() => api.attendance.fixes(), [], { every: 60000 })
  const all = useApi(() => api.attendance.all(), [], { every: 60000 })
  const [day, setDay] = useState(isoDay())
  const [dept, setDept] = useState('')
  const [q, setQ] = useState('')
  const rows = useMemo(() => (all.data || [])
    .filter((a) => (!day || a.date === day) && (!dept || a.department === dept) && (!q || `${a.userName} ${a.userEmail}`.toLowerCase().includes(q.toLowerCase())))
    .sort((a, b) => parse(b.checkInTime) - parse(a.checkInTime)), [all.data, day, dept, q])
  const save = () => downloadCsv(`attendance-${day || 'all'}.csv`, [['Date', 'Name', 'Email', 'Department', 'In', 'Out', 'Hours', 'Status', 'Late', 'Overtime'], ...rows.map((a) => [a.date, a.userName, a.userEmail, words(a.department), time(a.checkInTime), time(a.checkOutTime), a.totalWorkHours?.toFixed(2), words(label(a)), a.isLate ? 'Yes' : 'No', a.isOvertime ? 'Yes' : 'No'])])
  return (
    <>
      <PageHead title="Team attendance">{show === 'records' && <Button kind="quiet" onClick={save} disabled={!rows.length}><Download size={18} />Export CSV</Button>}</PageHead>
      <Tabs value={show} onChange={(v) => setParams(v === 'records' ? {} : { show: v }, { replace: true })} options={[['records', 'Records'], ['corrections', 'Corrections', fixes.data?.filter((c) => c.status === 'PENDING').length]]} />
      {show === 'corrections' ? <Corrections all={fixes} onChange={() => { fixes.reload(); all.reload() }} /> : <>
      <div className="filters">
        <Field label="Day" type="date" value={day} onChange={(e) => setDay(e.target.value)} hint="Clear it to see every day" />
        <Select label="Department" value={dept} onChange={(e) => setDept(e.target.value)} options={[['', 'All'], 'FINANCE', 'HR', 'BACKEND', 'FRONTEND', 'DEVOPS']} />
        <Field label="Person" type="search" value={q} onChange={(e) => setQ(e.target.value)} />
      </div>
      <Load of={all}>
        {() => rows.length ? <Table head={['Person', 'Department', 'Date', 'In', 'Out', 'Worked', 'Recorded as']} rows={rows.slice(0, 300).map((a) => ({ key: a.id, cells: [a.userName, words(a.department), date(a.date), time(a.checkInTime), time(a.checkOutTime), hours(a.totalWorkHours), <Status value={label(a)} />] }))} /> : <Empty title="No one matches">Try another day or clear the filters.</Empty>}
      </Load>
      {rows.length > 300 && <p>Showing the latest 300 of {rows.length}. The export has them all.</p>}
      </>}
    </>
  )
}
