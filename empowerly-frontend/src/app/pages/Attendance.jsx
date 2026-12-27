import { useMemo, useState } from 'react'
import { ChevronLeft, ChevronRight, Download } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { date, downloadCsv, hours, isoDay, monthName, parse, time, words } from '../../lib/format'
import { Button, Empty, Field, Load, PageHead, Panel, Select, Status, Table } from '../../ui'

const label = (a) => (a.status === 'CHECKED_IN' ? 'CHECKED_IN' : a.attendanceStatus)

export function MyAttendance() {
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
              {recs.length > 0 && (
                <Panel title="Day by day">
                  <Table head={['Date', 'In', 'Out', 'Worked', 'Recorded as']} rows={[...recs].reverse().map((r) => ({ key: r.id, cells: [date(r.date), time(r.checkInTime), time(r.checkOutTime), hours(r.totalWorkHours), <Status value={label(r)} />] }))} />
                </Panel>
              )}
            </>
          )
        }}
      </Load>
    </>
  )
}

export function TeamAttendance() {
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
      <PageHead title="Team attendance"><Button kind="quiet" onClick={save} disabled={!rows.length}><Download size={18} />Export CSV</Button></PageHead>
      <div className="filters">
        <Field label="Day" type="date" value={day} onChange={(e) => setDay(e.target.value)} hint="Clear it to see every day" />
        <Select label="Department" value={dept} onChange={(e) => setDept(e.target.value)} options={[['', 'All'], 'FINANCE', 'HR', 'BACKEND', 'FRONTEND', 'DEVOPS']} />
        <Field label="Person" type="search" value={q} onChange={(e) => setQ(e.target.value)} />
      </div>
      <Load of={all}>
        {() => rows.length ? <Table head={['Person', 'Department', 'Date', 'In', 'Out', 'Worked', 'Recorded as']} rows={rows.slice(0, 300).map((a) => ({ key: a.id, cells: [a.userName, words(a.department), date(a.date), time(a.checkInTime), time(a.checkOutTime), hours(a.totalWorkHours), <Status value={label(a)} />] }))} /> : <Empty title="No one matches">Try another day or clear the filters.</Empty>}
      </Load>
      {rows.length > 300 && <p>Showing the latest 300 of {rows.length}. The export has them all.</p>}
    </>
  )
}
