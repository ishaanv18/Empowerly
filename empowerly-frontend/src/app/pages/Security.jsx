import { useEffect, useState } from 'react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { dateTime, words } from '../../lib/format'
import { Button, Empty, Field, Load, PageHead, Select, Status, Table, Tabs, useAction, useConfirm } from '../../ui'

export function Security() {
  const [tab, setTab] = useState('alerts')
  const stats = useApi(() => api.security.stats())
  const data = useApi(() => ({ alerts: api.security.alerts, logins: api.security.logins, sessions: api.security.sessions })[tab](), [tab])
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const swap = (x) => { if (x) { data.setData((l) => l.map((y) => (y.id === x.id ? x : y))); stats.reload() } }
  const resolve = async (a) => {
    const n = await ask({ title: 'Resolve this alert', body: a.description, note: 'What did you find or do?', required: true, label: 'Resolve alert' })
    if (n !== false) swap(await run(a.id, () => api.security.resolve(a.id, n.trim()), 'Alert resolved.'))
  }
  const s = stats.data
  return (
    <>
      <PageHead title="Security"><Button small kind="quiet" onClick={() => { data.reload(); stats.reload() }}>Refresh</Button></PageHead>
      {s && <dl className="figures">{[[s.activeAlerts, 'new alerts'], [s.criticalAlerts, 'critical'], [s.failedLogins ?? 0, 'failed sign-ins, 24 hours'], [s.unusualLogins, 'unusual sign-ins']].map(([v, l]) => <div key={l}><dt>{v}</dt><dd>{l}</dd></div>)}</dl>}
      <Tabs value={tab} onChange={setTab} options={[['alerts', 'Alerts', s?.activeAlerts], ['logins', 'Sign-ins'], ['sessions', 'Sessions']]} />
      <Load of={data} empty={<Empty title="Nothing recorded">{tab === 'alerts' ? 'Three failed sign-ins in 10 minutes, or a sign-in late at night, will show up here.' : 'New activity will show up here. Older sign-ins are in the audit log.'}</Empty>}>
        {(l) => tab === 'alerts' ? (
          <ul className="notes">{l.map((a) => (
            <li key={a.id} className="note"><header><strong>{words(a.alertType)}</strong><span className="actions"><Status value={a.severity} /><Status value={a.status} /></span></header><p>{a.description}</p><p>{a.userName || 'Unknown'}, {dateTime(a.detectedAt)}</p>{a.resolution && <div className="replies"><p>{a.resolution}</p></div>}
              {a.status !== 'RESOLVED' && <div className="actions">{a.status === 'NEW' && <Button small kind="quiet" busy={busy === a.id} onClick={async () => swap(await run(a.id, () => api.security.review(a.id), 'Marked reviewed.'))}>Mark reviewed</Button>}<Button small onClick={() => resolve(a)}>Resolve</Button></div>}</li>
          ))}</ul>
        ) : tab === 'logins' ? <Table head={['When', 'Email', 'Result', 'Address', 'Note']} rows={l.map((x) => ({ key: x.id, cells: [dateTime(x.loginTime), x.email, <Status value={x.success ? 'SUCCESS' : 'FAILURE'} />, x.ipAddress || '–', x.failureReason || x.unusualReason || '–'] }))} />
          : <Table head={['When', 'Person', 'Action', 'Area', 'Address']} rows={l.map((x) => ({ key: x.id, cells: [dateTime(x.timestamp), x.userName || '–', words(x.action), words(x.actionType), x.ipAddress || '–'] }))} />}
      </Load>
      {confirm}
    </>
  )
}

const ACTIONS = ['LOGIN', 'LOGOUT', 'CREATE', 'UPDATE', 'DELETE', 'ALERT_GENERATE', 'ALERT_REVIEW', 'ALERT_RESOLVE', 'LEAVE_DAYS_UPDATE', 'LEAVE_RECOUNT', 'REGISTER', 'OTP_VERIFY', 'CHECK_IN', 'CHECK_OUT', 'CORRECTION_REQUEST', 'CORRECTION_APPROVE', 'CORRECTION_REJECT', 'CORRECTION_CANCEL', 'LEAVE_APPLY', 'LEAVE_APPROVE', 'LEAVE_REJECT', 'LEAVE_CANCEL', 'CALENDAR_UPDATE', 'PAYROLL_CREATE', 'PAYROLL_GENERATE', 'PAYROLL_UPDATE_ENTRY', 'PAYROLL_SUBMIT', 'PAYROLL_APPROVE', 'PAYROLL_REJECT', 'REPORT_DOWNLOAD', 'ANNOUNCEMENT_POST', 'ANNOUNCEMENT_DELETE', 'SALARY_UPDATE', 'CYCLE_CREATE', 'CYCLE_PUBLISH', 'CYCLE_CLOSE', 'CYCLE_REOPEN', 'CYCLE_EXTEND', 'REVIEW_SUBMIT', 'REVIEW_EVALUATE', 'REVIEW_APPROVE', 'REVIEW_REJECT', 'DOCUMENT_GENERATE', 'DOCUMENT_DELETE', 'DOCUMENT_DELETE_ALL', 'MEETING_CREATE', 'MEETING_JOIN', 'MEETING_LEAVE', 'MEETING_END']
const AREAS = ['USER', 'ATTENDANCE', 'LEAVE', 'WORK_CALENDAR', 'PAYROLL', 'PAYROLL_ENTRY', 'SALARY_STRUCTURE', 'REPORT', 'ANNOUNCEMENT', 'REVIEW_CYCLE', 'PERFORMANCE_REVIEW', 'MEETING', 'DOCUMENT', 'SECURITY_ALERT']
export function AuditLog() {
  const [f, setF] = useState({ action: '', entityType: '', status: '', search: '' })
  const [q, setQ] = useState('')
  const [page, setPage] = useState(0)
  // The backend reads the search text as a regular expression, so escape what people type.
  const search = q.trim().replace(/[.*+?^${}()|[\]\\]/g, '\\$&')
  useEffect(() => {
    if (search === f.search) return
    const t = setTimeout(() => { setF((x) => ({ ...x, search })); setPage(0) }, 350)
    return () => clearTimeout(t)
  }, [search, f.search])
  const logs = useApi(() => api.audit.list({ ...f, page, size: 25 }), [f, page])
  const set = (k) => (e) => { setF({ ...f, [k]: e.target.value }); setPage(0) }
  return (
    <>
      <PageHead title="Audit log" />
      <div className="filters">
        <Field label="Search" type="search" value={q} onChange={(e) => setQ(e.target.value)} />
        <Select label="Action" value={f.action} onChange={set('action')} options={[['', 'Any'], ...ACTIONS]} />
        <Select label="Area" value={f.entityType} onChange={set('entityType')} options={[['', 'Any'], ...AREAS]} />
        <Select label="Result" value={f.status} onChange={set('status')} options={[['', 'Any'], 'SUCCESS', 'FAILURE']} />
      </div>
      <Load of={logs}>
        {(p) => p.content.length ? (
          <>
            <Table head={['When', 'Who', 'Action', 'What happened', 'Result']} rows={p.content.map((l) => ({ key: l.id, cells: [dateTime(l.timestamp), <>{l.userName || l.userId || '–'}</>, words(l.action), l.description, <Status value={l.status} />] }))} />
            <div className="actions"><Button small kind="quiet" disabled={page === 0} onClick={() => setPage(page - 1)}>Newer</Button><span>Page {page + 1} of {p.totalPages}</span><Button small kind="quiet" disabled={page + 1 >= p.totalPages} onClick={() => setPage(page + 1)}>Older</Button></div>
          </>
        ) : <Empty title="No entries match">Loosen the filters to see more.</Empty>}
      </Load>
    </>
  )
}
