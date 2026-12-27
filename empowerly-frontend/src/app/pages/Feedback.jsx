import { useState } from 'react'
import { Copy } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useToast } from '../../lib/providers'
import { dateTime, words } from '../../lib/format'
import { Area, Button, Empty, Field, Load, PageHead, Panel, Select, Status, Tabs, useAction, useConfirm } from '../../ui'

const KINDS = ['WORKPLACE', 'BENEFITS', 'MANAGEMENT', 'OTHER']
const Replies = ({ of }) => of?.length > 0 && <div className="replies">{of.map((r, i) => <p key={i}><b>{r.repliedBy}</b> {r.content}</p>)}</div>

export function MyFeedback() {
  const toast = useToast()
  const open = useApi(() => api.feedback.published())
  const [f, setF] = useState({ subject: '', content: '', category: 'WORKPLACE' })
  const [token, setToken] = useState('')
  const [code, setCode] = useState('')
  const [found, setFound] = useState(null)
  const [run, busy] = useAction()
  const set = (k) => ({ value: f[k], required: true, onChange: (e) => setF({ ...f, [k]: e.target.value }) })
  const send = async (e) => {
    e.preventDefault()
    const r = await run('send', () => api.feedback.submit(f))
    if (r) { setToken(r.anonymousToken); setF({ ...f, subject: '', content: '' }) }
  }
  const look = async (e) => { e.preventDefault(); const r = await run('look', () => api.feedback.byToken(code.trim().toUpperCase()).catch((x) => { throw x.status === 404 ? new Error('No feedback has that code. Check it and try again.') : x })); setFound(r || null) }
  return (
    <>
      <PageHead title="Feedback" note="No name is stored with what you write here." />
      <div className="cols">
        <Panel title="Tell HR something">
          {token ? (
            <div className="kept">
              <p>Sent. Keep this code. It’s the only way to find your note again, and it won’t be shown twice.</p>
              <output className="token">{token}</output>
              <div className="actions"><Button small kind="quiet" onClick={() => navigator.clipboard.writeText(token).then(() => toast('Code copied.'), () => toast('Copy it by hand, the browser refused.', 'bad'))}><Copy size={16} />Copy code</Button><Button small kind="quiet" onClick={() => setToken('')}>Write another</Button></div>
            </div>
          ) : (
            <form onSubmit={send}>
              <Select label="About" options={KINDS} {...set('category')} />
              <Field label="Subject" maxLength={150} {...set('subject')} />
              <Area label="What’s on your mind" rows={5} {...set('content')} />
              <Button type="submit" busy={busy === 'send'}>Send without my name</Button>
            </form>
          )}
        </Panel>
        <Panel title="Check on a note">
          <form onSubmit={look}><Field label="Your code" value={code} required onChange={(e) => setCode(e.target.value)} /><Button type="submit" kind="quiet" busy={busy === 'look'}>Find my note</Button></form>
          {found && <div className="note"><header><strong>{found.subject}</strong><Status value={found.status} /></header><p>{found.content}</p><Replies of={[...(found.publicReplies || []), found.privateReply].filter(Boolean)} />{!found.privateReply && !found.publicReplies?.length && <p>No reply yet.</p>}</div>}
        </Panel>
        <Panel title="Answered in public" className="span">
          <Load of={open} empty={<Empty title="Nothing answered in public today">HR’s public answers stay up for a day.</Empty>}>
            {(fs) => <ul className="notes">{fs.map((x) => <li key={x.id} className="note"><header><strong>{x.subject}</strong><span>{words(x.category)}</span></header><p>{x.content}</p><Replies of={x.publicReplies} /></li>)}</ul>}
          </Load>
        </Panel>
      </div>
    </>
  )
}

export function FeedbackInbox() {
  const all = useApi(() => api.feedback.all(), [], { every: 60000 })
  const [tab, setTab] = useState('PENDING')
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const swap = (x) => x && all.setData((l) => l.map((y) => (y.id === x.id ? x : y)))
  const reply = async (f, pub) => {
    const t = await ask({ title: pub ? 'Answer in public' : 'Answer in private', body: pub ? 'Everyone can read the note and your answer.' : f.privateReply ? 'This replaces the private answer you already sent.' : 'Meant for the person with the code.', note: 'Your answer', required: true, label: 'Send answer' })
    if (t !== false && t.trim()) swap(await run(f.id, () => (pub ? api.feedback.replyPublic : api.feedback.replyPrivate)(f.id, t.trim()), 'Answer sent.'))
  }
  const clear = async () => {
    if (!(await ask({ title: 'Clear resolved notes?', body: 'Resolved notes older than a day are deleted for good.', label: 'Clear resolved notes', danger: true }))) return
    if (await run('clear', () => api.feedback.clear('RESOLVED'), 'Old resolved notes cleared.')) all.reload()
  }
  const n = (s) => all.data?.filter((f) => f.status === s).length
  return (
    <>
      <PageHead title="Feedback inbox" note="Notes arrive without names.">{n('RESOLVED') > 0 && <Button kind="quiet" onClick={clear} busy={busy === 'clear'}>Clear resolved</Button>}</PageHead>
      <Tabs value={tab} onChange={setTab} options={[['PENDING', 'New', n('PENDING')], ['REVIEWED', 'Answered'], ['RESOLVED', 'Resolved']]} />
      <Load of={all}>
        {(l) => {
          const rows = l.filter((f) => f.status === tab)
          return rows.length ? (
            <ul className="notes">
              {rows.map((f) => (
                <li key={f.id} className="note">
                  <header><strong>{f.subject}</strong><span>{words(f.category)}, {dateTime(f.submittedAt)}</span></header><p>{f.content}</p>
                  <Replies of={f.publicReplies} />{f.privateReply && <div className="replies"><p><b>{f.privateReply.repliedBy}, in private</b> {f.privateReply.content}</p></div>}
                  <div className="actions"><Button small kind="quiet" onClick={() => reply(f, false)}>Answer in private</Button><Button small kind="quiet" onClick={() => reply(f, true)}>Answer in public</Button>{f.status !== 'RESOLVED' && <Button small busy={busy === f.id} onClick={async () => swap(await run(f.id, () => api.feedback.status(f.id, 'RESOLVED'), 'Marked resolved.'))}>Mark resolved</Button>}</div>
                </li>
              ))}
            </ul>
          ) : <Empty title={tab === 'PENDING' ? 'Nothing new' : 'Nothing here yet'} />
        }}
      </Load>
      {confirm}
    </>
  )
}
