import { useState } from 'react'
import { AnimatePresence, motion } from 'motion/react'
import { Heart, MessageCircle, Sparkles, Trash2 } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { dateTime, words } from '../../lib/format'
import { Area, Button, Empty, Load, PageHead, Select, Tabs, useAction, useConfirm } from '../../ui'

const KINDS = ['ACHIEVEMENT', 'LEARNING', 'QUOTE', 'ANNOUNCEMENT']

export default function Wall() {
  const { user } = useAuth()
  const posts = useApi(() => api.wall.all(), [], { every: 60000 })
  const [kind, setKind] = useState('ALL')
  const [f, setF] = useState({ content: '', category: 'ACHIEVEMENT' })
  const [open, setOpen] = useState(null)
  const [reply, setReply] = useState('')
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const swap = (p) => posts.setData((ps) => ps.map((x) => (x.id === p.id ? p : x)))

  const post = async (e) => {
    e.preventDefault()
    const p = await run('post', () => api.wall.create({ ...f, content: f.content.trim() }), 'Posted.')
    if (p) { posts.setData((ps) => [p, ...(ps || [])]); setF({ ...f, content: '' }) }
  }
  const idea = async () => {
    const r = await run('idea', () => api.wall.quote(f.category))
    if (r) setF({ ...f, content: r.quote })
  }
  const like = async (p) => { const r = await run(null, () => api.wall.like(p.id)); if (r) swap(r) }
  const comment = async (e, p) => {
    e.preventDefault()
    if (!reply.trim()) return
    const r = await run(`c${p.id}`, () => api.wall.comment(p.id, reply.trim()))
    if (r) { swap(r); setReply('') }
  }
  const remove = async (p) => {
    if (await ask({ title: 'Delete this post?', body: 'Its likes and comments go with it.', label: 'Delete post', danger: true }))
      if (await run(p.id, () => api.wall.remove(p.id), 'Post deleted.')) posts.setData((ps) => ps.filter((x) => x.id !== p.id))
  }
  return (
    <>
      <PageHead title="Wall" />
      <form className="composer" onSubmit={post}>
        <Area label="Share some good news" rows={3} required maxLength={1000} value={f.content} onChange={(e) => setF({ ...f, content: e.target.value })} />
        <div className="actions">
          <Select label="Kind" value={f.category} options={KINDS} onChange={(e) => setF({ ...f, category: e.target.value })} />
          <Button kind="quiet" busy={busy === 'idea'} onClick={idea}><Sparkles size={17} />Suggest a quote</Button>
          <Button type="submit" busy={busy === 'post'}>Post</Button>
        </div>
      </form>
      <Tabs value={kind} onChange={setKind} options={[['ALL', 'All'], ...KINDS.map((k) => [k, words(k)])]} />
      <Load of={posts} empty={<Empty title="The wall is empty">Your post would be the first.</Empty>}>
        {(ps) => (
          <ul className="wall">
            <AnimatePresence initial={false}>
              {ps.filter((p) => kind === 'ALL' || p.category === kind).map((p) => {
                const mine = p.likes.includes(user.id)
                return (
                  <motion.li key={p.id} layout initial={{ opacity: 0, scale: 0.95 }} animate={{ opacity: 1, scale: 1 }} exit={{ opacity: 0 }} className={`k-${(p.category || '').toLowerCase()}`}>
                    <span>{words(p.category)}</span>
                    <p className="says">{p.content}</p>
                    <footer>
                      <div><strong>{p.authorName}</strong><span>{p.isHRPost && `${words(p.authorRole)}, `}{dateTime(p.createdAt)}</span></div>
                      <button type="button" aria-pressed={mine} aria-label={`Like, ${p.likes.length}`} onClick={() => like(p)}><Heart size={18} fill={mine ? 'currentColor' : 'none'} />{p.likes.length}</button>
                      <button type="button" aria-expanded={open === p.id} aria-label={`Comments, ${p.comments.length}`} onClick={() => { setOpen(open === p.id ? null : p.id); setReply('') }}><MessageCircle size={18} />{p.comments.length}</button>
                      {(p.authorId === user.id || user.role !== 'EMPLOYEE') && <button type="button" aria-label="Delete post" onClick={() => remove(p)}><Trash2 size={18} /></button>}
                    </footer>
                    {open === p.id && (
                      <div className="comments">
                        {p.comments.map((c, i) => <p key={i}><b>{c.userName}</b> {c.content}</p>)}
                        <form onSubmit={(e) => comment(e, p)}><input className="plain-input" aria-label="Your comment" placeholder="Your comment" value={reply} onChange={(e) => setReply(e.target.value)} /><Button type="submit" small busy={busy === `c${p.id}`}>Send</Button></form>
                      </div>
                    )}
                  </motion.li>
                )
              })}
            </AnimatePresence>
          </ul>
        )}
      </Load>
      {confirm}
    </>
  )
}
