import { useState } from 'react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { date, dateTime, words } from '../../lib/format'
import { Avatar, Button, Empty, Field, Load, PageHead, Select, Status, Table, useAction, useConfirm } from '../../ui'

export function People() {
  const { user } = useAuth()
  const all = useApi(() => api.users.all())
  const [q, setQ] = useState('')
  const [dept, setDept] = useState('')
  const [role, setRole] = useState('')
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const rows = (all.data || []).filter((p) => (!dept || p.department === dept) && (!role || p.role === role) && `${p.name} ${p.email}`.toLowerCase().includes(q.toLowerCase()))
  const remove = async (p) => {
    if (!(await ask({ title: `Remove ${p.name}?`, body: `This deletes ${p.email} and all data linked to the account. It can’t be undone.`, label: 'Remove account', danger: true }))) return
    if (await run(p.id, () => api.users.remove(p.id), `${p.name} was removed.`)) all.reload()
  }
  const resetMfa = async (p) => {
    if (!(await ask({ title: `Reset two-step sign-in for ${p.name}?`, body: 'Do this only if they’ve lost their phone and recovery codes. Speak to them first, not by email: someone pretending to be them could ask too. Their password alone will be enough until they turn it on again.', label: 'Reset it', danger: true }))) return
    if (await run(p.id, () => api.users.resetMfa(p.id), `${p.name} can sign in with their password.`)) all.reload()
  }
  const setRoleOf = async (p, next) => {
    const body = next === 'EMPLOYEE' ? 'They will lose access to everyone else’s records.' : next === 'HR' ? 'They will see everyone’s pay, leave and reviews.' : 'They will be able to approve payroll, change roles and remove accounts.'
    if (!(await ask({ title: `Make ${p.name} ${next === 'HR' ? 'HR' : next === 'ADMIN' ? 'an admin' : 'an employee'}?`, body, label: 'Change role' }))) return
    if (await run(p.id, () => api.users.setRole(p.id, next), `${p.name}’s role was changed.`)) all.reload()
  }
  const setManagerOf = async (p, id) => {
    const boss = all.data.find((x) => x.id === id)
    if (!(await ask({ title: boss ? `Make ${boss.name} the manager of ${p.name}?` : `Remove the manager of ${p.name}?`, body: boss ? `${boss.name} will see ${p.name}’s leave and attendance corrections, with the reasons, and can answer them. HR and admins still can too.` : 'Only HR and admins will answer their requests.', label: boss ? 'Set manager' : 'Remove manager' }))) return
    if (await run(p.id, () => api.users.setManager(p.id, id), boss ? `${p.name} now reports to ${boss.name}.` : `${p.name} has no manager now.`)) all.reload()
  }
  const bosses = [...(all.data || [])].filter((x) => x.verified).sort((a, b) => a.name.localeCompare(b.name))
  return (
    <>
      <PageHead title="People" note={all.data && `${rows.length} of ${all.data.length}`} />
      <div className="filters">
        <Field label="Name or email" type="search" value={q} onChange={(e) => setQ(e.target.value)} />
        <Select label="Department" value={dept} onChange={(e) => setDept(e.target.value)} options={[['', 'All'], 'FINANCE', 'HR', 'BACKEND', 'FRONTEND', 'DEVOPS']} />
        <Select label="Role" value={role} onChange={(e) => setRole(e.target.value)} options={[['', 'All'], 'EMPLOYEE', 'HR', 'ADMIN']} />
      </div>
      <Load of={all}>
        {() => rows.length ? <Table head={['Person', 'Department', 'Role', 'Manager', 'Joined', 'Email check', '']} rows={rows.map((p) => ({ key: p.id, cells: [<span className="who"><Avatar name={p.name} size={30} /><span>{p.name}<small>{p.email}</small></span></span>, words(p.department), user.role === 'ADMIN' && p.id !== user.id && p.verified ? <select className="plain-input" aria-label={`Role of ${p.name}`} value={p.role} disabled={busy === p.id} onChange={(e) => setRoleOf(p, e.target.value)}>{['EMPLOYEE', 'HR', 'ADMIN'].map((r) => <option key={r} value={r}>{words(r)}</option>)}</select> : words(p.role), <select className="plain-input" aria-label={`Manager of ${p.name}`} value={p.managerId || ''} disabled={busy === p.id} onChange={(e) => setManagerOf(p, e.target.value)}><option value="">None</option>{bosses.filter((x) => x.id !== p.id).map((x) => <option key={x.id} value={x.id}>{x.name}</option>)}</select>, date(p.createdAt), <Status value={p.verified ? 'ACTIVE' : 'PENDING'} label={p.verified ? 'Confirmed' : 'Not confirmed'} />, user.role === 'ADMIN' && p.id !== user.id && <span className="actions">{p.mfaEnabled && <Button small kind="quiet" busy={busy === p.id} onClick={() => resetMfa(p)}>Reset two-step</Button>}<Button small kind="quiet" busy={busy === p.id} onClick={() => remove(p)}>Remove</Button></span>] }))} /> : <Empty title="No one matches" />}
      </Load>
      {confirm}
    </>
  )
}

export function ContactMessages() {
  const all = useApi(() => api.contact.all())
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const remove = async (m) => (await ask({ title: 'Delete this message?', body: `From ${m.name}: ${m.subject}`, label: 'Delete message', danger: true })) && (await run(m.id, () => api.contact.remove(m.id), 'Message deleted.')) && all.reload()
  return (
    <>
      <PageHead title="Contact messages" note="Sent through the public contact page." />
      <Load of={all} empty={<Empty title="No messages" />}>
        {(l) => <ul className="notes">{[...l].sort((a, b) => String(b.submittedAt).localeCompare(String(a.submittedAt))).map((m) => <li key={m.id} className="note"><header><strong>{m.subject}</strong><span>{dateTime(m.submittedAt)}</span></header><p>{m.message}</p><div className="actions"><span>{m.name}, <a href={`mailto:${encodeURIComponent(m.email)}`}>{m.email}</a></span><Button small kind="quiet" busy={busy === m.id} onClick={() => remove(m)}>Delete</Button></div></li>)}</ul>}
      </Load>
      {confirm}
    </>
  )
}
