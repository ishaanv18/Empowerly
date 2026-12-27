import { useState } from 'react'
import { api } from '../lib/api'
import { Area, Button, Field, useAction } from '../ui'
import Building from './Building'
import { hourOf } from '../lib/format'

const blank = { name: '', email: '', subject: '', message: '' }
export default function Contact() {
  const [f, setF] = useState(blank)
  const [sent, setSent] = useState(false)
  const [run, busy] = useAction()
  const set = (k) => ({ value: f[k], onChange: (e) => setF({ ...f, [k]: e.target.value }), required: true })
  const submit = async (e) => {
    e.preventDefault()
    if (await run('send', () => api.contact.submit(f))) { setSent(true); setF(blank) }
  }
  return (
    <div className="page-morning contact">
      <div>
        <h1 className="wake"><span>Knock on</span> <span>the door</span></h1>
        {sent ? (
          <div className="sent">
            <p>Thank you. Your message is saved and an admin can read it.</p>
            <Button kind="quiet" onClick={() => setSent(false)}>Write another</Button>
          </div>
        ) : (
          <form onSubmit={submit}>
            <div className="row">
              <Field label="Name" autoComplete="name" {...set('name')} />
              <Field label="Email" type="email" autoComplete="email" {...set('email')} />
            </div>
            <Field label="Subject" {...set('subject')} />
            <Area label="Message" rows={6} {...set('message')} />
            <Button type="submit" busy={busy === 'send'}>Send message</Button>
          </form>
        )}
      </div>
      <Building hour={hourOf(new Date())} />
    </div>
  )
}
