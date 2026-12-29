import { useState } from 'react'
import { ArrowLeft, Download } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { date, isoDay, money, monthName, plural, saveBlob, words } from '../../lib/format'
import { Area, Avatar, Button, Empty, Field, Load, Modal, PageHead, Panel, Select, Status, Table, useAction, useConfirm } from '../../ui'

const sum = (o) => Object.values(o || {}).reduce((a, b) => a + b, 0)
const MONTHS = Array.from({ length: 12 }, (_, i) => [i + 1, monthName(i + 1)])

function Slip({ p }) {
  const Lines = ({ title, of }) => (
    <div><h3>{title}</h3><dl>{Object.entries(of || {}).map(([k, v]) => <div key={k}><dt>{words(k)}</dt><dd>{money(v)}</dd></div>)}</dl></div>
  )
  return (
    <article className="slip">
      <header><div><h2>{monthName(p.month, p.year)}</h2><span>{p.employeeName}</span></div><div><span>Take home</span><strong>{money(p.netSalary)}</strong></div></header>
      <div className="slip-cols">
        <Lines title="Earned" of={{ Basic: p.basicSalary, ...p.allowances }} />
        <Lines title="Taken off" of={p.deductions} />
      </div>
      <dl className="totals">
        <div><dt>Gross</dt><dd>{money(p.grossSalary)}</dd></div>
        <div><dt>Deductions</dt><dd>{money(sum(p.deductions))}</dd></div>
        <div><dt>Days present</dt><dd>{p.presentDays} of {p.workingDays}</dd></div>
        {p.halfDays > 0 && <div><dt>Half days</dt><dd>{p.halfDays}</dd></div>}
        <div><dt>Leave, paid and unpaid</dt><dd>{p.paidLeaves} and {p.unpaidLeaves}</dd></div>
        {p.overtimeHours > 0 && <div><dt>Overtime hours, not paid extra</dt><dd>{p.overtimeHours}</dd></div>}
      </dl>
    </article>
  )
}

export function MyPayslips() {
  const slips = useApi(() => api.payroll.payslips())
  const [id, setId] = useState(null)
  const [run, busy] = useAction()
  const now = slips.data?.find((p) => p.id === id) || slips.data?.[0]
  const download = () => run('pdf', async () => saveBlob(`Payslip ${monthName(now.month, now.year)}.pdf`, await api.payroll.payslipPdf(now.id)))
  return (
    <>
      <PageHead title="Payslips">{now && <Button busy={busy === 'pdf'} onClick={download}><Download size={18} />Download PDF</Button>}</PageHead>
      <Load of={slips} empty={<Empty title="No payslips yet">They appear once an admin approves a month’s payroll.</Empty>}>
        {(ps) => (
            <div className="slips">
              <ul className="month-list">{ps.map((p) => <li key={p.id}><button type="button" aria-pressed={p.id === now.id} onClick={() => setId(p.id)}><strong>{monthName(p.month, p.year)}</strong><span>{money(p.netSalary)}</span></button></li>)}</ul>
              <Slip p={now} />
            </div>
        )}
      </Load>
    </>
  )
}

export function PayrollRuns() {
  const { user } = useAuth()
  const hr = user.role === 'HR'
  const t = new Date()
  const runs = useApi(() => api.payroll.all())
  const [id, setId] = useState(null)
  const [open, setOpen] = useState(false)
  const [f, setF] = useState({ month: t.getMonth() + 1, year: t.getFullYear(), hrNotes: '' })
  const [run, busy] = useAction()
  const now = runs.data?.find((r) => r.id === id)
  if (now) return <Run r={now} hr={hr} back={() => setId(null)} reload={runs.reload} />

  const create = async (e) => {
    e.preventDefault()
    if (runs.data?.some((r) => r.month === +f.month && r.year === +f.year)) return run('new', () => Promise.reject(new Error('That month already has a payroll run.')))
    const r = await run('new', () => api.payroll.create({ ...f, month: +f.month, year: +f.year }), 'Draft created.')
    if (r) { setOpen(false); await runs.reload(); setId(r.id) }
  }
  return (
    <>
      <PageHead title="Payroll" note={hr ? 'Create a month, fill it from salaries, then send it to an admin.' : 'Runs that HR has sent for approval come first.'}>{hr && <Button onClick={() => setOpen(true)}>New payroll run</Button>}</PageHead>
      <Load of={runs} empty={<Empty title="No payroll runs yet">{hr ? 'Start with the current month.' : 'HR has not prepared one yet.'}</Empty>}>
        {(rs) => <Table onRow={setId} head={['Month', 'Status', 'People', 'Total', 'Prepared by', '']} rows={[...rs].sort((a, b) => (hr ? 0 : (b.status === 'PENDING_APPROVAL') - (a.status === 'PENDING_APPROVAL'))).map((r) => ({ key: r.id, cells: [<strong>{monthName(r.month, r.year)}</strong>, <Status value={r.status} />, r.totalEmployees, money(r.totalAmount), r.createdByName || '–', <Button small kind="quiet">Open</Button>] }))} />}
      </Load>
      <Modal open={open} onClose={() => setOpen(false)} title="New payroll run">
        <form onSubmit={create}>
          <div className="row">
            <Select label="Month" value={f.month} options={MONTHS} onChange={(e) => setF({ ...f, month: e.target.value })} />
            <Field label="Year" type="number" min={2020} max={2100} required value={f.year} onChange={(e) => setF({ ...f, year: e.target.value })} />
          </div>
          <Area label="Notes (optional)" rows={2} value={f.hrNotes} onChange={(e) => setF({ ...f, hrNotes: e.target.value })} />
          <Button type="submit" busy={busy === 'new'}>Create draft</Button>
        </form>
      </Modal>
    </>
  )
}

const Whole = ({ children }) => <span style={{ whiteSpace: 'nowrap' }}>{children}</span>
const away = (e) => [[e.halfDays, 'half'], [e.paidLeaves, 'paid leave'], [e.unpaidLeaves, 'unpaid']].filter(([n]) => n > 0).map(([n, l]) => `${n} ${l}`).join(', ') || '–'

function Run({ r, hr, back, reload }) {
  const entries = useApi(() => api.payroll.entries(r.id), [r.id])
  const [edit, setEdit] = useState(null)
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const list = entries.data || []
  const total = list.reduce((a, e) => a + e.netSalary, 0)
  const missing = list.filter((e) => e.missingDays > 0)
  const gap = missing.length > 0 ? ` ${plural(missing.length, 'person has', 'people have')} days with no record, and will be paid for them.` : ''
  const draft = r.status === 'DRAFT'
  const title = monthName(r.month, r.year)
  const act = async (key, fn, done) => { if (await run(key, fn, done)) { await reload(); entries.reload() } }

  const submit = async () => (await ask({ title: `Send ${title} for approval?`, body: `${plural(list.length, 'person', 'people')}, ${money(total)} in total.${gap} You can’t edit it after this.`, label: 'Send for approval' })) && act('submit', () => api.payroll.submit(r.id), 'Sent for approval.')
  const refill = async () => (await ask({ title: `Fill ${title} again?`, body: 'Salaries, attendance and leave are read again. Any changes you made to the lines are lost.', label: 'Fill again', danger: true })) && act('gen', () => api.payroll.generate(r.id), 'Filled again.')
  const approve = async () => {
    const n = await ask({ title: `Approve ${title}?`, body: `This issues payslips to ${plural(list.length, 'person', 'people')}, ${money(total)} in total.${gap}`, note: 'Note to HR (optional)', label: 'Approve payroll' })
    if (n !== false) act('approve', () => api.payroll.approve(r.id, n.trim()), 'Approved. Payslips are out.')
  }
  const reject = async () => {
    const n = await ask({ title: `Reject ${title}?`, note: 'What needs fixing', required: true, label: 'Reject payroll', danger: true })
    if (n !== false) act('reject', () => api.payroll.reject(r.id, n.trim() || 'No reason given'), 'Rejected. HR can see your reason.')
  }
  const remove = async () => {
    if (!(await ask({ title: `Delete ${title}?`, body: 'Every line in this run is deleted, and any payslips for the month. This can’t be undone.', label: 'Delete payroll run', danger: true }))) return
    if (await run('del', () => api.payroll.remove(r.id), 'Payroll run deleted.')) { back(); reload() }
  }
  return (
    <>
      <Button kind="quiet" small onClick={back}><ArrowLeft size={16} />All runs</Button>
      <PageHead title={title}>
        {hr && draft && !list.length && !entries.loading && <Button busy={busy === 'gen'} onClick={() => act('gen', () => api.payroll.generate(r.id), 'Filled from salaries.')}>Fill from salaries</Button>}
        {hr && draft && list.length > 0 && <Button kind="quiet" busy={busy === 'gen'} onClick={refill}>Fill again</Button>}
        {hr && draft && list.length > 0 && <Button busy={busy === 'submit'} onClick={submit}>Send for approval</Button>}
        {!hr && r.status === 'PENDING_APPROVAL' && <><Button kind="quiet" onClick={reject} busy={busy === 'reject'}>Reject</Button><Button onClick={approve} busy={busy === 'approve'}>Approve payroll</Button></>}
        {hr && (draft || r.status === 'REJECTED') && <Button kind="danger" onClick={remove} busy={busy === 'del'}>Delete</Button>}
      </PageHead>
      <dl className="figures">
        <div><dt><Status value={r.status} /></dt><dd>{r.approvedByName ? `by ${r.approvedByName}` : 'status'}</dd></div>
        <div><dt>{list.length}</dt><dd>people</dd></div>
        <div><dt>{money(total)}</dt><dd>take-home total</dd></div>
      </dl>
      {r.rejectionReason && <p className="form-error">Rejected: {r.rejectionReason}. Delete this run and create the month again to fix it.</p>}
      {r.hrNotes && <p><b>HR:</b> {r.hrNotes}</p>}
      {r.adminNotes?.trim() && <p><b>Admin:</b> {r.adminNotes}</p>}
      {missing.length > 0 && r.status !== 'APPROVED' && <p className="form-error">{plural(missing.length, 'person has', 'people have')} working days with no check-in and no approved leave. Pay isn’t cut for these.{hr && draft && ' Edit the line to count a day as unpaid leave, or approve their leave and fill again.'}</p>}
      <Load of={entries} empty={<Empty title="No lines yet">{hr ? 'Filling adds everyone who has a salary set. Add salaries first if someone is missing.' : 'This run has no one in it.'}</Empty>}>
        {(es) => <Table head={['Person', 'Gross', 'Deductions', 'Take home', 'Present', 'Half and leave', 'No record', '']} rows={es.map((e) => ({ key: e.id, cells: [e.employeeName, <Whole>{money(e.grossSalary)}</Whole>, <Whole>{money(sum(e.deductions))}</Whole>, <Whole><strong>{money(e.netSalary)}</strong></Whole>, <Whole>{e.presentDays} of {e.workingDays}</Whole>, away(e), e.missingDays > 0 ? <Status value="PENDING" label={plural(e.missingDays, 'day')} /> : '–', hr && draft && <Button small kind="quiet" onClick={() => setEdit(e)}>Edit</Button>] }))} />}
      </Load>
      {edit && <EditLine e={edit} close={() => setEdit(null)} saved={(x) => { entries.setData((es) => es.map((y) => (y.id === x.id ? x : y))); setEdit(null) }} />}
      {confirm}
    </>
  )
}

function EditLine({ e, close, saved }) {
  const [f, setF] = useState({ ...e, halfDays: e.halfDays || 0, missingDays: e.missingDays || 0, notes: e.notes || '' })
  const [run, busy] = useAction()
  const num = (k, label, extra) => <Field label={label} type="number" min={0} step="any" required value={f[k]} onChange={(x) => setF({ ...f, [k]: x.target.value })} {...extra} />
  const save = async (x) => {
    x.preventDefault()
    const n = (k) => Number(f[k]) || 0
    const body = { basicSalary: n('basicSalary'), allowances: Object.fromEntries(Object.entries(f.allowances).map(([k, v]) => [k, Number(v) || 0])), deductions: e.deductions, workingDays: Math.round(n('workingDays')), presentDays: Math.round(n('presentDays')), paidLeaves: Math.round(n('paidLeaves')), unpaidLeaves: Math.round(n('unpaidLeaves')), halfDays: Math.round(n('halfDays')), missingDays: Math.round(n('missingDays')), overtimeHours: n('overtimeHours'), penalties: n('penalties'), notes: f.notes }
    const r = await run('save', () => api.payroll.updateEntry(e.id, body), 'Line updated.')
    if (r) saved(r)
  }
  return (
    <Modal open onClose={close} title={e.employeeName} wide>
      <form onSubmit={save}>
        <h3>Pay</h3>
        <div className="row">
          {num('basicSalary', 'Basic')}
          {Object.keys(f.allowances || {}).map((k) => <Field key={k} label={words(k)} type="number" min={0} step="any" value={f.allowances[k]} onChange={(x) => setF({ ...f, allowances: { ...f.allowances, [k]: x.target.value } })} />)}
          {num('penalties', 'Penalties')}
        </div>
        <h3>Days</h3>
        <div className="row">{num('workingDays', 'Working days', { min: 1, max: 31 })}{num('presentDays', 'Present', { max: 31 })}{num('halfDays', 'Half days', { max: 31 })}{num('paidLeaves', 'Paid leave', { max: 31 })}{num('unpaidLeaves', 'Unpaid leave', { max: 31 })}{num('missingDays', 'No record', { max: 31 })}{num('overtimeHours', 'Overtime hours')}</div>
        <Area label="Notes" rows={2} value={f.notes} onChange={(x) => setF({ ...f, notes: x.target.value })} />
        <p>An unpaid day takes off one day’s basic pay, and a half day takes off half of that. Days with no record and overtime hours don’t change pay. To settle a day with no record, take it off “No record” and add it to the right box.</p>
        <Button type="submit" busy={busy === 'save'}>Save line</Button>
      </form>
    </Modal>
  )
}

const PARTS = [['basicSalary', 'Basic salary'], ['hra', 'House rent'], ['da', 'Dearness'], ['travelAllowance', 'Travel'], ['medicalAllowance', 'Medical'], ['otherAllowances', 'Other']]
export function Salaries() {
  const all = useApi(async () => {
    const [people, structures] = await Promise.all([api.users.all(), api.payroll.structures()])
    const today = isoDay()
    // Same choice the payroll engine makes: the newest structure in force today.
    return people.map((p) => ({ ...p, pay: structures.filter((s) => s.employeeId === p.id && s.effectiveFrom <= today && (!s.effectiveTo || s.effectiveTo >= today)).sort((a, b) => b.effectiveFrom.localeCompare(a.effectiveFrom))[0] }))
  })
  const [who, setWho] = useState(null)
  const [f, setF] = useState({})
  const [run, busy] = useAction()
  const start = (p) => { setWho(p); setF(p.pay || { basicSalary: '', hra: 0, da: 0, travelAllowance: 0, medicalAllowance: 0, otherAllowances: 0, taxPercentage: 10, pfPercentage: 12, effectiveFrom: isoDay() }) }
  const field = (k, label, extra) => <Field key={k} label={label} type="number" min={0} step="any" required value={f[k] ?? ''} onChange={(e) => setF({ ...f, [k]: e.target.value })} {...extra} />
  const gross = PARTS.reduce((a, [k]) => a + (Number(f[k]) || 0), 0)
  const net = gross * (1 - (f.taxPercentage || 0) / 100) - ((f.basicSalary || 0) * (f.pfPercentage || 0)) / 100
  const save = async (e) => {
    e.preventDefault()
    const n = Object.fromEntries([...PARTS.map(([k]) => k), 'taxPercentage', 'pfPercentage'].map((k) => [k, Number(f[k]) || 0]))
    // Sending the existing id updates that record. Without it the backend would keep two active salaries.
    if (await run('save', () => api.payroll.saveStructure({ ...f, ...n, employeeId: who.id }), 'Salary saved.')) { setWho(null); all.reload() }
  }
  return (
    <>
      <PageHead title="Salaries" note="Only people with a salary set are included when payroll is filled." />
      <Load of={all} empty={<Empty title="No people yet" />}>
        {(ps) => <Table head={['Person', 'Department', 'Basic', 'Gross', 'In force since', '']} rows={ps.map((p) => ({ key: p.id, cells: [<span className="who"><Avatar name={p.name} size={30} />{p.name}</span>, words(p.department), p.pay ? money(p.pay.basicSalary) : <Status value="PENDING" label="Not set" />, p.pay ? money(PARTS.reduce((a, [k]) => a + (p.pay[k] || 0), 0)) : '–', p.pay ? date(p.pay.effectiveFrom) : '–', <Button small kind="quiet" onClick={() => start(p)}>{p.pay ? 'Edit' : 'Set salary'}</Button>] }))} />}
      </Load>
      <Modal open={!!who} onClose={() => setWho(null)} title={`Salary for ${who?.name}`} wide>
        <form onSubmit={save}>
          <div className="row">{PARTS.map(([k, l]) => field(k, l, k === 'basicSalary' ? { min: 1 } : {}))}</div>
          <div className="row">{field('taxPercentage', 'Tax, %', { max: 100 })}{field('pfPercentage', 'Provident fund, %', { max: 100 })}<Field label="In force from" type="date" required max={isoDay()} value={f.effectiveFrom || ''} onChange={(e) => setF({ ...f, effectiveFrom: e.target.value })} /></div>
          <p>Gross {money(gross)}, about <strong>{money(net)}</strong> to take home each month.</p>
          <Button type="submit" busy={busy === 'save'}>Save salary</Button>
        </form>
      </Modal>
    </>
  )
}
