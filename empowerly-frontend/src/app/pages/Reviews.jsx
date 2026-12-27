import { useState } from 'react'
import { ArrowLeft } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { date, dateTime, isoLocal, parse, plural, words } from '../../lib/format'
import { Area, Avatar, Button, Empty, Field, Load, Meter, Modal, PageHead, Panel, Status, Table, Tabs, useAction, useConfirm } from '../../ui'

const SKILLS = ['Communication', 'Teamwork', 'TechnicalSkills', 'Attendance', 'ProblemSolving']
const avg = (r) => { const v = Object.values(r || {}); return v.length ? v.reduce((a, b) => a + b, 0) / v.length : 0 }

const Rate = ({ value = {}, onChange }) => (
  <div className="rates">
    {SKILLS.map((s) => (
      <fieldset key={s}>
        <legend>{words(s)}</legend>
        <div>{[1, 2, 3, 4, 5].map((n) => <label key={n} className={n <= (value[s] || 0) ? 'lit' : ''}><input type="radio" name={s} required checked={value[s] === n} onChange={() => onChange({ ...value, [s]: n })} /><span>{n}</span></label>)}</div>
      </fieldset>
    ))}
  </div>
)
const Compare = ({ r }) => (
  <Table head={['Skill', 'Own rating', 'HR rating']} rows={SKILLS.map((s) => ({ key: s, cells: [words(s), r.employeeRatings?.[s] ?? '–', r.hrRatings?.[s] ?? '–'] }))} />
)
const Written = ({ r }) => (
  <dl className="written">{[['Wins', r.achievements], ['Struggles', r.challenges], ['Goals', r.goals], ['In their words', r.employeeComment], ['HR’s comment', r.hrComment]].filter(([, t]) => t).map(([l, t]) => <div key={l}><dt>{l}</dt><dd>{t}</dd></div>)}</dl>
)

export function MyReviews() {
  const all = useApi(async () => {
    const cycles = (await api.reviews.cycles()).filter((c) => c.status !== 'DRAFT')
    const mine = await Promise.all(cycles.map((c) => api.reviews.mine(c.id)))
    // No review record means this cycle was opened for other people.
    return cycles.map((c, i) => ({ c, r: mine[i] })).filter((x) => x.r)
  })
  const [form, setForm] = useState(null)
  const [f, setF] = useState({})
  const [run, busy] = useAction()
  const text = (k) => ({ value: f[k] || '', onChange: (e) => setF({ ...f, [k]: e.target.value }) })
  const submit = async (e) => {
    e.preventDefault()
    if (await run('go', () => api.reviews.submit({ cycleId: form.id, ...f }), 'Self-review sent to HR.')) { setForm(null); all.reload() }
  }
  return (
    <>
      <PageHead title="My reviews" note="Your rating counts for 40% of the final score, HR’s for 60%." />
      <Load of={all} empty={<Empty title="No reviews for you yet">When HR opens a cycle that includes you, it shows up here.</Empty>}>
        {(xs) => xs.map(({ c, r }) => {
          const canWrite = c.status === 'ACTIVE' && r.status === 'PENDING' && parse(c.endDate) > new Date()
          return (
            <Panel key={c.id} title={c.name} action={<Status value={r.status} label={r.status === 'PENDING' ? (canWrite ? 'Waiting for you' : 'Missed') : undefined} />}>
              <p>{canWrite ? `Open until ${dateTime(c.endDate)}` : `Closed ${date(c.endDate)}`}</p>
              {canWrite && <Button onClick={() => { setF({ ratings: {} }); setForm(c) }}>Write self-review</Button>}
              {r.finalScore !== null && r.finalScore !== undefined && <div className="final"><strong>{r.finalScore.toFixed(2)}</strong><span>of 5</span><Meter value={r.finalScore} max={5} label="Final score" /></div>}
              {r.status !== 'PENDING' && <details><summary>Read the full review</summary><Compare r={r} /><Written r={r} /></details>}
            </Panel>
          )
        })}
      </Load>
      <Modal open={!!form} onClose={() => setForm(null)} title={form?.name || ''} wide>
        <form onSubmit={submit}>
          <Rate value={f.ratings} onChange={(ratings) => setF({ ...f, ratings })} />
          <Area label="What went well" rows={3} required {...text('achievements')} />
          <Area label="What was hard" rows={3} {...text('challenges')} />
          <Area label="Goals for the next period" rows={3} required {...text('goals')} />
          <Area label="Anything else" rows={2} {...text('comment')} />
          <p>You can send this once, so read it over first.</p>
          <Button type="submit" busy={busy === 'go'}>Send self-review</Button>
        </form>
      </Modal>
    </>
  )
}

export function ReviewCycles() {
  const { user } = useAuth()
  const hr = user.role === 'HR'
  const cycles = useApi(() => api.reviews.cycles())
  const [id, setId] = useState(null)
  const [make, setMake] = useState(false)
  const [reopen, setReopen] = useState(null)
  const [until, setUntil] = useState('')
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const now = cycles.data?.find((c) => c.id === id)
  if (now) return <Cycle c={now} hr={hr} back={() => { setId(null); cycles.reload() }} />
  const act = async (c, fn, done) => (await run(c.id, fn, done)) && cycles.reload()
  const close = async (c) => (await ask({ title: `Close ${c.name}?`, body: 'No more self-reviews can be sent. You can reopen it later.', label: 'Close cycle' })) && act(c, () => api.reviews.close(c.id), 'Cycle closed.')
  const remove = async (c) => (await ask({ title: `Delete ${c.name}?`, body: `All ${c.totalReviews} reviews in it are deleted too. This can’t be undone.`, label: 'Delete cycle', danger: true })) && act(c, () => api.reviews.removeCycle(c.id), 'Cycle deleted.')
  return (
    <>
      <PageHead title="Review cycles">{hr && <Button onClick={() => setMake(true)}>New cycle</Button>}</PageHead>
      <Load of={cycles} empty={<Empty title="No cycles yet">{hr ? 'Create one, publish it, and people can start their self-reviews.' : 'HR has not opened one yet.'}</Empty>}>
        {(cs) => (
          <ul className="cycles">
            {cs.map((c) => (
              <li key={c.id}>
                <header><h2>{c.name}</h2><Status value={c.status} /></header>
                <p>{date(c.startDate)} to {dateTime(c.endDate)}. {c.submittedReviews} waiting for HR, {c.approvedReviews} of {c.totalReviews} approved.</p>
                <Meter value={c.approvedReviews} max={c.totalReviews} label="Approved reviews" />
                <div className="actions">
                  <Button small onClick={() => setId(c.id)}>Open reviews</Button>
                  {hr && c.status === 'DRAFT' && <Button small kind="quiet" busy={busy === c.id} onClick={() => act(c, () => api.reviews.publish(c.id), 'Published. People can start now.')}>Publish</Button>}
                  {hr && c.status === 'ACTIVE' && <><Button small kind="quiet" disabled={busy === c.id} onClick={() => act(c, () => api.reviews.extend(c.id, 1440), 'Deadline moved by a day.')}>Add a day</Button><Button small kind="quiet" onClick={() => close(c)}>Close</Button></>}
                  {hr && c.status === 'CLOSED' && <Button small kind="quiet" onClick={() => { setReopen(c); setUntil(isoLocal(new Date(Date.now() + 7 * 864e5))) }}>Reopen</Button>}
                  {hr && <Button small kind="quiet" onClick={() => remove(c)}>Delete</Button>}
                </div>
              </li>
            ))}
          </ul>
        )}
      </Load>
      {make && <NewCycle close={() => setMake(false)} made={() => { setMake(false); cycles.reload() }} />}
      <Modal open={!!reopen} onClose={() => setReopen(null)} title={`Reopen ${reopen?.name}`}>
        <form onSubmit={async (e) => { e.preventDefault(); if (await act(reopen, () => api.reviews.reopen(reopen.id, `${until}:00`), 'Cycle reopened.') !== false) setReopen(null) }}>
          <Field label="New deadline" type="datetime-local" required min={isoLocal(new Date())} value={until} onChange={(e) => setUntil(e.target.value)} />
          <Button type="submit">Reopen cycle</Button>
        </form>
      </Modal>
      {confirm}
    </>
  )
}

function NewCycle({ close, made }) {
  const [f, setF] = useState({ name: '', startDate: isoLocal(new Date()), endDate: isoLocal(new Date(Date.now() + 14 * 864e5)), targetScope: 'ALL' })
  const [ids, setIds] = useState([])
  const people = useApi(() => api.users.all())
  const [run, busy] = useAction()
  const set = (k) => ({ value: f[k], required: true, onChange: (e) => setF({ ...f, [k]: e.target.value }) })
  const some = f.targetScope === 'SPECIFIC'
  const save = async (e) => {
    e.preventDefault()
    if (await run('new', () => api.reviews.createCycle({ ...f, startDate: `${f.startDate}:00`, endDate: `${f.endDate}:00`, targetEmployeeIds: some ? ids : [] }), 'Draft cycle created. Publish it when you are ready.')) made()
  }
  return (
    <Modal open onClose={close} title="New review cycle">
      <form onSubmit={save}>
        <Field label="Name" placeholder="Year-end review" {...set('name')} />
        <div className="row"><Field label="Starts" type="datetime-local" {...set('startDate')} /><Field label="Deadline" type="datetime-local" min={f.startDate} {...set('endDate')} /></div>
        <Tabs value={f.targetScope} onChange={(targetScope) => setF({ ...f, targetScope })} options={[['ALL', 'Everyone'], ['SPECIFIC', 'Chosen people', ids.length]]} />
        {some && <Pick people={people.data || []} ids={ids} setIds={setIds} />}
        <Button type="submit" busy={busy === 'new'} disabled={some && !ids.length}>Create draft</Button>
      </form>
    </Modal>
  )
}
export const Pick = ({ people, ids, setIds }) => {
  const [q, setQ] = useState('')
  return (
    <div className="pick">
      <input className="plain-input" type="search" aria-label="Find people" placeholder="Find people" value={q} onChange={(e) => setQ(e.target.value)} />
      <ul>{people.filter((p) => `${p.name} ${p.email}`.toLowerCase().includes(q.toLowerCase())).map((p) => <li key={p.id}><label><input type="checkbox" checked={ids.includes(p.id)} onChange={() => setIds(ids.includes(p.id) ? ids.filter((x) => x !== p.id) : [...ids, p.id])} />{p.name}<span>{words(p.department)}</span></label></li>)}</ul>
    </div>
  )
}

function Cycle({ c, hr, back }) {
  const rs = useApi(() => api.reviews.byCycle(c.id), [c.id])
  const [r, setR] = useState(null)
  const [f, setF] = useState({})
  const [run, busy] = useAction()
  const swap = (x) => { rs.setData((l) => l.map((y) => (y.id === x.id ? x : y))); setR(x) }
  const act = async (key, fn, done) => { const x = await run(key, fn, done); if (x) swap(x) }
  const open = (x) => { setR(x); setF({ hrRatings: x.hrRatings || {}, hrComment: x.hrComment || '' }) }
  const score = r && avg(r.employeeRatings) * 0.4 + avg(f.hrRatings) * 0.6
  const canScore = hr && ['PENDING', 'SUBMITTED', 'REVIEWED'].includes(r?.status)
  return (
    <>
      <Button kind="quiet" small onClick={back}><ArrowLeft size={16} />All cycles</Button>
      <PageHead title={c.name}><Status value={c.status} /></PageHead>
      <Load of={rs} empty={<Empty title="No one is in this cycle" />}>
        {(l) => <Table onRow={(id) => open(l.find((x) => x.id === id))} head={['Person', 'Status', 'Own average', 'HR average', 'Final', '']} rows={l.map((x) => ({ key: x.id, cells: [<span className="who"><Avatar name={x.employeeName} size={30} />{x.employeeName}</span>, <Status value={x.status} label={x.status === 'PENDING' ? 'Not sent yet' : undefined} />, avg(x.employeeRatings).toFixed(1), avg(x.hrRatings).toFixed(1), x.finalScore?.toFixed(2) ?? '–', <Button small kind="quiet">Open</Button>] }))} />}
      </Load>
      <Modal open={!!r} onClose={() => setR(null)} title={r?.employeeName || ''} wide>
        {r && (
          <form onSubmit={(e) => { e.preventDefault(); act('score', () => api.reviews.evaluate(r.id, f), 'Score saved.') }}>
            {r.status === 'PENDING' && <p className="form-error">No self-review yet. If you score now, their 40% counts as zero.</p>}
            <Written r={r} />
            {canScore ? (
              <>
                <Compare r={r} />
                <h3>Your ratings</h3>
                <Rate value={f.hrRatings} onChange={(hrRatings) => setF({ ...f, hrRatings })} />
                <Area label="Comment" rows={3} value={f.hrComment} onChange={(e) => setF({ ...f, hrComment: e.target.value })} />
                <div className="actions"><strong className="grow-1">Final score {score.toFixed(2)}</strong><Button type="submit" busy={busy === 'score'} kind={r.status === 'REVIEWED' ? 'quiet' : 'primary'}>{r.status === 'REVIEWED' ? 'Update score' : 'Save score'}</Button></div>
              </>
            ) : <Compare r={r} />}
            {hr && r.status === 'REVIEWED' && <div className="actions end"><Button kind="quiet" busy={busy === 'no'} onClick={() => act('no', () => api.reviews.reject(r.id), 'Review rejected.')}>Reject review</Button><Button busy={busy === 'ok'} onClick={() => act('ok', () => api.reviews.approve(r.id), 'Review approved.')}>Approve review</Button></div>}
          </form>
        )}
      </Modal>
    </>
  )
}
