import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Link2 } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth, useToast } from '../../lib/providers'
import { dateTime, dayMonth, isoLocal, parse, time } from '../../lib/format'
import { Area, Button, Empty, Field, Load, Modal, PageHead, Status, Tabs, useAction, useConfirm } from '../../ui'
import { Pick } from './Reviews'

const over = (m) => ['ENDED', 'CANCELLED'].includes(m.status)
const soon = () => { const d = new Date(Date.now() + 36e5); d.setMinutes(0); return isoLocal(d) }

export default function Meetings() {
  const { user } = useAuth()
  const toast = useToast()
  const nav = useNavigate()
  const all = useApi(() => api.meetings.mine(), [], { every: 30000 })
  const people = useApi(() => api.users.colleagues())
  const [tab, setTab] = useState('next')
  const [open, setOpen] = useState(false)
  const [f, setF] = useState({})
  const [ids, setIds] = useState([])
  const [code, setCode] = useState('')
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const start = () => { setF({ title: '', description: '', scheduledTime: soon(), duration: 30 }); setIds([]); setOpen(true) }
  const set = (k) => ({ value: f[k] ?? '', onChange: (e) => setF({ ...f, [k]: e.target.value }) })
  const make = async (e) => {
    e.preventDefault()
    if (await run('new', () => api.meetings.create({ ...f, duration: +f.duration, scheduledTime: `${f.scheduledTime}:00`, participantIds: ids }), 'Meeting scheduled.')) { setOpen(false); all.reload() }
  }
  const answer = async (m, s) => (await run(m.id, () => api.meetings.answer(m.id, user.id, s))) && all.reload()
  const end = async (m) => (await ask({ title: `End ${m.title}?`, body: 'It closes for everyone and moves to past meetings.', label: 'End meeting', danger: true })) && (await run(m.id, () => api.meetings.end(m.id), 'Meeting ended.')) && all.reload()
  const clear = async () => (await ask({ title: 'Clear your meetings?', body: 'Meetings you host are deleted for everyone, including ones still to come. You are also removed from the attendee lists of others’ meetings. This can’t be undone.', label: 'Clear meetings', danger: true })) && (await run('clear', api.meetings.clear, 'Meetings cleared.')) && all.reload()
  const copy = async (m) => {
    const url = `${location.origin}/app/room/${m.meetingLink}`
    try { await navigator.clipboard.writeText(url); toast('Link copied.') } catch { toast(url) }
  }
  return (
    <>
      <PageHead title="Meetings">
        <form className="inline" onSubmit={(e) => { e.preventDefault(); const c = code.trim().split('/').pop(); if (c) nav(`/app/room/${encodeURIComponent(c)}`) }}><input className="plain-input" aria-label="Meeting link or code" placeholder="Link or code" value={code} onChange={(e) => setCode(e.target.value)} /><Button type="submit" kind="quiet">Join</Button></form>
        <Button onClick={start}>Schedule a meeting</Button>
      </PageHead>
      <Tabs value={tab} onChange={setTab} options={[['next', 'Coming up'], ['past', 'Past']]} />
      <Load of={all}>
        {(ms) => {
          const rows = ms.filter((m) => over(m) === (tab === 'past')).sort((a, b) => (tab === 'past' ? -1 : 1) * (parse(a.scheduledTime) - parse(b.scheduledTime)))
          return rows.length ? (
            <ul className="meets">
              {rows.map((m) => {
                const me = m.participants.find((p) => p.userId === user.id)
                return (
                  <li key={m.id}>
                    <time><strong>{time(m.scheduledTime)}</strong>{dayMonth(m.scheduledTime)}</time>
                    <div><h2>{m.title}</h2><p>{m.duration} min, hosted by {m.hostId === user.id ? 'you' : m.hostName}</p>{m.description && <p>{m.description}</p>}
                      {m.participants.length > 0 && <ul>{m.participants.map((p) => <li key={p.userId}>{p.userName || 'Former colleague'} <Status value={p.status} /></li>)}</ul>}</div>
                    {!over(m) && (
                      <div className="actions">
                        {me?.status === 'INVITED' && <><Button small kind="quiet" onClick={() => answer(m, 'DECLINED')}>Decline</Button><Button small kind="quiet" onClick={() => answer(m, 'ACCEPTED')}>Accept</Button></>}
                        <button type="button" className="icon-btn" aria-label="Copy meeting link" onClick={() => copy(m)}><Link2 size={18} /></button>
                        {m.hostId === user.id && <Button small kind="quiet" busy={busy === m.id} onClick={() => end(m)}>End</Button>}
                        <Link className="btn primary small" to={`/app/room/${m.meetingLink}`}>{m.status === 'IN_PROGRESS' ? 'Join now' : 'Open room'}</Link>
                      </div>
                    )}
                  </li>
                )
              })}
            </ul>
          ) : <Empty title={tab === 'past' ? 'No past meetings' : 'Nothing scheduled'}>{tab === 'next' && 'Schedule one and invite your colleagues.'}</Empty>
        }}
      </Load>
      {all.data?.length > 0 && <Button kind="quiet" small onClick={clear}>Clear all my meetings</Button>}
      <Modal open={open} onClose={() => setOpen(false)} title="Schedule a meeting">
        <form onSubmit={make}>
          <Field label="Title" required {...set('title')} />
          <div className="row"><Field label="When" type="datetime-local" required min={isoLocal(new Date())} {...set('scheduledTime')} /><Field label="Minutes" type="number" min={5} max={480} required {...set('duration')} /></div>
          <Area label="What it’s about (optional)" rows={2} {...set('description')} />
          <Pick people={people.data || []} ids={ids} setIds={setIds} />
          <Button type="submit" busy={busy === 'new'}>Schedule{ids.length ? ` with ${ids.length}` : ''}</Button>
        </form>
      </Modal>
      {confirm}
    </>
  )
}
