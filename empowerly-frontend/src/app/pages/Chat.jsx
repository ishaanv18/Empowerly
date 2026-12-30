import { useEffect, useMemo, useRef, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { ArrowLeft, Plus, Send, Trash2 } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { date, dayMonth, isoDay, time, words } from '../../lib/format'
import { Avatar, Button, Empty, Load, Modal, useAction, useConfirm } from '../../ui'

export default function Chat() {
  const { user } = useAuth()
  const list = useApi(() => api.chat.conversations(), [], { every: 10000 })
  const [who, setWho] = useState(useLocation().state?.who || null) // {id, name, dept, conv}; the office opens a chat this way
  const [find, setFind] = useState(false)
  const [run] = useAction()
  const [ask, confirm] = useConfirm()
  const conv = who?.conv || list.data?.find((c) => c.otherUserId === who?.id)?.id
  // The backend sends no push for chat, so an open conversation is checked every few seconds.
  const msgs = useApi(() => (conv ? api.chat.messages(conv) : Promise.resolve([])), [conv], { every: 4000 })
  const [text, setText] = useState('')
  const [sending, setSending] = useState(false)
  const pane = useRef(null)
  const count = msgs.data?.length || 0
  useEffect(() => {
    if (pane.current) pane.current.scrollTop = pane.current.scrollHeight
    if (conv && count) api.chat.read(conv).then(() => { list.reload(); window.dispatchEvent(new Event('empowerly:read')) }, () => {})
  }, [conv, count]) // eslint-disable-line react-hooks/exhaustive-deps

  const send = async (e) => {
    e.preventDefault()
    const body = text.trim()
    if (!body || sending) return
    setSending(true)
    const m = await run('send', () => api.chat.send(who.id, body))
    setSending(false)
    if (!m) return
    setText('')
    if (conv) msgs.setData((l) => [...(l || []), m])
    else setWho({ ...who, conv: m.conversationId })
    list.reload()
  }
  const drop = async (m) => {
    const mine = m.senderId === user.id
    if (!(await ask({ title: mine ? 'Delete this message for both of you?' : 'Delete this message for you?', body: mine ? undefined : 'The sender will still see it.', label: 'Delete message', danger: true }))) return
    if (await run(m.id, () => (mine ? api.chat.deleteForAll : api.chat.deleteForMe)(m.id))) msgs.reload()
  }
  const clear = async () => {
    if (!(await ask({ title: 'Clear all your chats?', body: 'Every message disappears from your side. Other people keep theirs.', label: 'Clear my chats', danger: true }))) return
    if (await run('clear', api.chat.clear, 'Your chats are cleared.')) { setWho(null); list.reload() }
  }
  const sorted = useMemo(() => [...(list.data || [])].sort((a, b) => String(b.lastMessageTime).localeCompare(String(a.lastMessageTime))), [list.data])
  let day = ''
  return (
    <div className={`chat ${who ? 'talking' : ''}`}>
      <section className="chat-list">
        <header><h1>Chat</h1><button type="button" className="icon-btn" aria-label="New conversation" onClick={() => setFind(true)}><Plus /></button></header>
        <Load of={list} empty={<Empty title="No conversations yet"><Button small onClick={() => setFind(true)}>Message someone</Button></Empty>}>
          {() => (
            <ul>
              {sorted.map((c) => (
                <li key={c.id}>
                  <button type="button" aria-current={who?.id === c.otherUserId || undefined} onClick={() => setWho({ id: c.otherUserId, name: c.otherUserName, dept: c.otherUserDepartment, conv: c.id })}>
                    <Avatar name={c.otherUserName || '?'} /><div><strong>{c.otherUserName}</strong><span>{c.lastMessage}</span></div>
                    <small>{String(c.lastMessageTime).startsWith(isoDay()) ? time(c.lastMessageTime) : dayMonth(c.lastMessageTime)}</small>{c.unreadCount > 0 && <b>{c.unreadCount}</b>}
                  </button>
                </li>
              ))}
            </ul>
          )}
        </Load>
        {sorted.length > 0 && <Button kind="quiet" small onClick={clear}>Clear my chats</Button>}
      </section>
      <section className="chat-room">
        {!who ? <Empty title="Pick a conversation">Or start a new one with the plus button.</Empty> : (
          <>
            <header><button type="button" className="icon-btn back" aria-label="Back to conversations" onClick={() => setWho(null)}><ArrowLeft /></button><Avatar name={who.name || '?'} /><div><strong>{who.name}</strong><span>{words(who.dept)}</span></div></header>
            <div className="bubbles" ref={pane}>
              {(msgs.data || []).map((m) => {
                const d = date(m.timestamp)
                const head = d !== day && (day = d)
                return (
                  <div key={m.id} className={m.senderId === user.id ? 'mine' : ''}>
                    {head && <em>{head}</em>}
                    <p>{m.content}<time>{time(m.timestamp)}</time></p>
                    <button type="button" className="icon-btn" aria-label="Delete message" onClick={() => drop(m)}><Trash2 size={15} /></button>
                  </div>
                )
              })}
              {!msgs.loading && !count && <Empty title={`Say hello to ${who.name}`} />}
            </div>
            <form onSubmit={send}><input className="plain-input" aria-label="Message" placeholder="Message" value={text} onChange={(e) => setText(e.target.value)} /><button className="icon-btn go" aria-label="Send" disabled={!text.trim() || sending}><Send size={18} /></button></form>
          </>
        )}
      </section>
      <FindPerson open={find} close={() => setFind(false)} pick={(p) => { setWho({ id: p.id, name: p.name, dept: p.department }); setFind(false) }} />
      {confirm}
    </div>
  )
}

function FindPerson({ open, close, pick }) {
  const [q, setQ] = useState('')
  const people = useApi(() => (open ? api.users.colleagues() : Promise.resolve([])), [open])
  const hits = (people.data || []).filter((p) => `${p.name} ${p.email}`.toLowerCase().includes(q.toLowerCase()))
  return (
    <Modal open={open} onClose={close} title="Message someone">
      <input className="plain-input" type="search" aria-label="Name or email" placeholder="Name or email" value={q} onChange={(e) => setQ(e.target.value)} />
      <Load of={people}>
        {() => hits.length ? <ul className="find">{hits.map((p) => <li key={p.id}><button type="button" onClick={() => pick(p)}><Avatar name={p.name} /><div><strong>{p.name}</strong><span>{words(p.role)}, {words(p.department)}</span></div></button></li>)}</ul> : <p>No one by that name.</p>}
      </Load>
    </Modal>
  )
}
