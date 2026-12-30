import { useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { ChevronLeft, ChevronRight, Download } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { isoDay, money, monthName, saveBlob, words } from '../../lib/format'
import { Button, Empty, Field, Load, PageHead, Panel, Select, Table, useAction } from '../../ui'

const PAY = {
  APPROVED: 'Pay comes from the approved payroll.',
  REJECTED: 'Pay comes from a payroll that was rejected, so it isn’t final.',
  DRAFT: 'Pay comes from a payroll that isn’t approved yet, so it can still change.',
  PENDING_APPROVAL: 'Pay comes from a payroll that isn’t approved yet, so it can still change.',
}
const dept = (d) => (d ? words(d) : 'Account removed')
const percent = (n) => (n === null || n === undefined ? '–' : `${n}%`)
const leave = (d) => [[d.paidLeave, 'paid'], [d.unpaidLeave, 'unpaid']].filter(([n]) => n > 0).map(([n, l]) => `${n} ${l}`).join(', ') || '–'
const HEAD = ['Attendance', 'Present', 'Half days', 'Late', 'Leave', 'No record', 'Overtime', 'Net pay']
const cells = (d, pay) => [...(d ? [percent(d.attendance), d.present, d.halfDays, d.late, leave(d), d.missing, `${d.overtimeHours} h`] : Array(7).fill('–')), pay ? money(pay.net) : '–']

/** The month is in the address, so a report can be bookmarked. */
export default function Reports() {
  const now = isoDay().slice(0, 7)
  const [params, setParams] = useSearchParams()
  const wanted = params.get('month')
  const asked = /^20\d{2}-(0[1-9]|1[0-2])$/.test(wanted) && wanted <= now ? wanted : now
  const [y, m] = asked.split('-').map(Number)
  const move = (d) => setParams({ month: isoDay(new Date(y, m - 1 + d, 1)).slice(0, 7) }, { replace: true })
  const report = useApi(() => api.reports.month(y, m), [asked])
  const [only, setOnly] = useState('')
  const [q, setQ] = useState('')
  const [run, busy] = useAction()
  const save = (kind, ending) => run(kind, async () => saveBlob(`Empowerly report ${asked}.${ending}`, await api.reports.file(y, m, kind)))
  const ready = !!report.data
  return (
    <>
      <PageHead title="Reports" note="Attendance, leave and pay for one month, for the whole company.">
        <Button kind="quiet" busy={busy === 'excel'} disabled={!ready} onClick={() => save('excel', 'xlsx')}><Download size={18} />Excel</Button>
        <Button kind="quiet" busy={busy === 'pdf'} disabled={!ready} onClick={() => save('pdf', 'pdf')}><Download size={18} />PDF</Button>
        <span className="months">
          <button type="button" className="icon-btn" aria-label="Previous month" onClick={() => move(-1)}><ChevronLeft /></button>
          <strong className="month" aria-live="polite">{monthName(m, y)}</strong>
          <button type="button" className="icon-btn" aria-label="Next month" disabled={asked === now} onClick={() => move(1)}><ChevronRight /></button>
        </span>
      </PageHead>
      <Load of={report}>
        {(r) => {
          const { days, pay, people } = r.total
          const shown = r.people.filter((p) => (!only || p.department === only) && (p.name || '').toLowerCase().includes(q.trim().toLowerCase()))
          return (
            <>
              <dl className="figures">
                {[[people, 'people'], [percent(days.attendance), 'attendance'], [days.paidLeave + days.unpaidLeave, 'days of leave'], [days.missing, 'days with no record'], [days.overtimeHours, 'overtime hours'], [pay ? money(pay.net) : '–', 'net pay']].map(([v, l]) => <div key={l}><dt>{v}</dt><dd>{l}</dd></div>)}
              </dl>
              <p>{!r.finished && 'This month isn’t over, so these are the numbers so far. '}{PAY[r.payroll] || 'No payroll has been filled for this month, so pay is empty.'}</p>
              <Panel title="Departments">
                <Table head={['Department', 'People', ...HEAD]} rows={r.departments.map((g) => ({ key: g.department || 'gone', cells: [<strong>{dept(g.department)}</strong>, g.people, ...cells(g.days, g.pay)] }))} />
              </Panel>
              <Panel title="People">
                <div className="filters">
                  <Select label="Department" value={only} onChange={(e) => setOnly(e.target.value)} options={[['', 'All'], ...r.departments.filter((g) => g.department).map((g) => g.department)]} />
                  <Field label="Person" type="search" value={q} onChange={(e) => setQ(e.target.value)} />
                </div>
                {shown.length ? <Table head={['Person', 'Department', ...HEAD]} rows={shown.map((p) => ({ key: p.id, cells: [<strong>{p.name}</strong>, dept(p.department), ...cells(p.days, p.pay)] }))} /> : <Empty title="No one matches">Clear the filters to see everyone.</Empty>}
              </Panel>
              <p>Attendance is the share of days people came, out of the working days they weren’t on leave. A half day counts as half. No record means a working day with no check-in and no approved leave. The downloads always hold everyone, with hours worked, gross pay and deductions too.</p>
            </>
          )
        }}
      </Load>
    </>
  )
}
