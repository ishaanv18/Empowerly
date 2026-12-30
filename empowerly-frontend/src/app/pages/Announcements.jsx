import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { dateTime, words } from '../../lib/format'
import { Area, Button, Empty, Field, Load, Modal, PageHead, Select, useAction, useConfirm } from '../../ui'

const BLANK = { title: '', text: '', department: '' }
const reach = (d) => (d ? words(d) : 'everyone')

/** The bell links here with the announcement's id, which brings that one into view. */
export default function Announcements() {
  const { user } = useAuth()
  const staff = user.role !== 'EMPLOYEE'
  const [params] = useSearchParams()
  const show = params.get('show')
  const all = useApi(() => api.announcements.all(), [], { every: 60000 })
  const [open, setOpen] = useState(false)
  const [f, setF] = useState(BLANK)
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const set = (k) => ({ value: f[k], onChange: (e) => setF({ ...f, [k]: e.target.value }) })
  const found = !!show && !!all.data?.some((a) => a.id === show)
  // Already on this page when the bell brought news: fetch it now instead of at the next minute
  useEffect(() => { if (show && all.data && !found) all.reload() }, [show]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => { if (found) document.getElementById(`a-${show}`)?.scrollIntoView({ block: 'center' }) }, [found, show])

  const post = async (e) => {
    e.preventDefault()
    const a = await run('post', () => api.announcements.post({ ...f, department: f.department || null }), `Posted for ${reach(f.department)}.`)
    if (a) { all.setData((l) => [a, ...(l || [])]); setOpen(false); setF(BLANK) }
  }
  const remove = async (a) => {
    if (await ask({ title: 'Delete this announcement?', body: `“${a.title}” disappears for everyone, and from behind the bell.`, label: 'Delete announcement', danger: true }))
      if (await run(a.id, () => api.announcements.remove(a.id), 'Announcement deleted.')) all.setData((l) => l.filter((x) => x.id !== a.id))
  }
  return (
    <>
      <PageHead title="Announcements" note={staff ? 'News for the whole company or one department. People see it behind the bell and on Today.' : 'News from HR for you and your department.'}>{staff && <Button onClick={() => setOpen(true)}>New announcement</Button>}</PageHead>
      <Load of={all} empty={<Empty title="No announcements yet">{staff ? 'Your first one goes to everyone you choose.' : 'News from HR shows up here.'}</Empty>}>
        {(l) => (
          <ul className="notes announced">
            {l.map((a) => (
              <li key={a.id} id={`a-${a.id}`} className={`note ${a.id === show ? 'picked' : ''}`}>
                <header><h2>{a.title}</h2><span>For {reach(a.department)}</span></header>
                <p>{a.text}</p>
                <footer><span>{a.authorName}, {dateTime(a.createdAt)}</span>{staff && <Button small kind="quiet" busy={busy === a.id} onClick={() => remove(a)}>Delete</Button>}</footer>
              </li>
            ))}
          </ul>
        )}
      </Load>
      <Modal open={open} onClose={() => setOpen(false)} title="New announcement">
        <form onSubmit={post}>
          <Field label="Title" required maxLength={100} {...set('title')} />
          <Area label="Message" required rows={7} maxLength={3000} {...set('text')} />
          <Select label="Who is it for" options={[['', 'Everyone'], 'FINANCE', 'HR', 'BACKEND', 'FRONTEND', 'DEVOPS']} {...set('department')} />
          <p>It shows behind their bell straight away. No email is sent, and it can’t be edited afterwards.</p>
          <Button type="submit" busy={busy === 'post'}>Post for {reach(f.department)}</Button>
        </form>
      </Modal>
      {confirm}
    </>
  )
}
