import { useState } from 'react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { date, isoDay, plural, weekday, words } from '../../lib/format'
import { Button, Empty, Field, Load, PageHead, Panel, Select, Table, Tabs, useAction, useConfirm } from '../../ui'

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
const RULES = [['', 'Working day'], ['1,2,3,4,5', 'Day off'], ['2,4', 'Off on the 2nd and 4th'], ['1,3', 'Off on the 1st and 3rd'], ['1,3,5', 'Off on the 1st, 3rd and 5th']]

function Week({ daysOff, saved }) {
  const [f, setF] = useState(() => Object.fromEntries(DAYS.map((d) => [d, (daysOff[d] || []).join(',')])))
  const [run, busy] = useAction()
  const save = async (e) => {
    e.preventDefault()
    const body = Object.fromEntries(DAYS.filter((d) => f[d]).map((d) => [d, f[d].split(',').map(Number)]))
    const r = await run('week', () => api.calendar.daysOff(body), 'Weekly days off saved.')
    if (r) saved(r)
  }
  return (
    <form onSubmit={save}>
      <div className="row">
        {DAYS.map((d) => <Select key={d} label={d[0] + d.slice(1).toLowerCase()} value={f[d]} options={RULES.some(([v]) => v === f[d]) ? RULES : [...RULES, [f[d], `Off in weeks ${f[d]}`]]} onChange={(e) => setF({ ...f, [d]: e.target.value })} />)}
      </div>
      <Button type="submit" busy={busy === 'week'}>Save days off</Button>
    </form>
  )
}

function Holidays({ list, saved }) {
  const thisYear = isoDay().slice(0, 4)
  const years = [...new Set([thisYear, String(+thisYear + 1), ...list.map((h) => h.date.slice(0, 4))])].sort()
  const [year, setYear] = useState(thisYear)
  const [f, setF] = useState({ date: '', name: '' })
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const add = async (e) => {
    e.preventDefault()
    const r = await run('add', () => api.calendar.addHoliday(f.date, f.name), 'Holiday saved.')
    if (r) { saved(r); setYear(f.date.slice(0, 4)); setF({ date: '', name: '' }) }
  }
  const remove = async (h) => {
    if (!(await ask({ title: `Remove ${h.name}?`, body: `${weekday(h.date)} becomes a normal day again.`, label: 'Remove holiday', danger: true }))) return
    const r = await run(h.date, () => api.calendar.removeHoliday(h.date), 'Holiday removed.')
    if (r) saved(r)
  }
  const rows = list.filter((h) => h.date.startsWith(year))
  return (
    <>
      <form onSubmit={add}>
        <div className="row">
          <Field label="Date" type="date" required value={f.date} onChange={(e) => setF({ ...f, date: e.target.value })} />
          <Field label="Name" required maxLength={80} value={f.name} onChange={(e) => setF({ ...f, name: e.target.value })} />
        </div>
        <Button type="submit" busy={busy === 'add'}>Add holiday</Button>
      </form>
      <Tabs value={year} onChange={setYear} options={years.map((y) => [y, y])} />
      {rows.length ? <Table head={['Day', 'Holiday', '']} rows={rows.map((h) => ({ key: h.date, cells: [weekday(h.date), <strong>{h.name}</strong>, <Button small kind="quiet" busy={busy === h.date} onClick={() => remove(h)}>Remove</Button>] }))} /> : <Empty title={`No holidays in ${year} yet`}>Payroll counts every other day as a working day.</Empty>}
      {confirm}
    </>
  )
}

const TYPES = [['casual', 'Casual'], ['sick', 'Sick'], ['paid', 'Paid']]

function YearlyDays({ list, saved }) {
  const [year, setYear] = useState(list[0].year)
  const [f, setF] = useState(() => Object.fromEntries(list.map((d) => [d.year, d])))
  const [run, busy] = useAction()
  const save = async (e) => {
    e.preventDefault()
    const r = await run('days', () => api.leave.setDays(year, Object.fromEntries(TYPES.map(([k]) => [k, Number(f[year][k])]))), `Yearly leave for ${year} saved.`)
    if (r) saved(r)
  }
  return (
    <form onSubmit={save}>
      <Tabs value={year} onChange={setYear} options={list.map((d) => [d.year, String(d.year)])} />
      <div className="row">
        {TYPES.map(([k, l]) => <Field key={k} label={`${l} days`} type="number" min={0} max={100} step={1} required value={f[year][k]} onChange={(e) => setF({ ...f, [year]: { ...f[year], [k]: e.target.value } })} />)}
      </div>
      <p>Everyone gets the same number. Changing it updates balances straight away, but leave that’s already approved stays as it is. Later years start with the same numbers.</p>
      <Button type="submit" busy={busy === 'days'}>Save days for {year}</Button>
    </form>
  )
}

function Miscounted({ list, saved }) {
  const [run, busy] = useAction()
  const fix = async (l) => {
    const r = await run(l.id, () => api.leave.recount(l.id), l.unpaid ? 'Marked as paid leave.' : 'Counted in the right year.')
    if (r) saved(r)
  }
  return (
    <Panel title="Leave counted in the wrong year">
      <p>These were approved before leave was counted in the year it’s taken. Nothing changes until you press the button. If a payroll for those dates is already filled, fill it again.</p>
      <Table head={['Person', 'Leave', 'Dates', 'Problem', '']} rows={list.map((l) => ({ key: l.id, cells: [<strong>{l.name}</strong>, `${words(l.leaveType)}, ${plural(l.numberOfDays, 'day')}`, `${date(l.startDate)} to ${date(l.endDate)}`, l.unpaid ? `Unpaid because ${l.countedIn} was used up` : `Taken from ${l.countedIn}`, <Button small kind="quiet" busy={busy === l.id} onClick={() => fix(l)}>{l.unpaid ? 'Make it paid' : 'Count it again'}</Button>] }))} />
    </Panel>
  )
}

export default function Calendar() {
  const days = useApi(() => api.leave.days(), [], { fresh: true })
  const wrong = useApi(() => api.leave.miscounted())
  const cal = useApi(() => api.calendar.view(), [], { fresh: true })
  return (
    <>
      <PageHead title="Work calendar" note="Payroll and leave use this to count working days. Payrolls that are already filled don’t change until you fill them again." />
      <Load of={cal}>
        {(c) => (
          <>
            {wrong.data?.length > 0 && <Miscounted list={wrong.data} saved={wrong.setData} />}
            <Panel title="Weekly days off"><Week daysOff={c.daysOff} saved={cal.setData} /></Panel>
            <Panel title="Holidays"><Holidays list={c.holidays} saved={cal.setData} /></Panel>
            <Panel title="Yearly leave"><Load of={days}>{(d) => <YearlyDays list={d} saved={days.setData} />}</Load></Panel>
          </>
        )}
      </Load>
    </>
  )
}
