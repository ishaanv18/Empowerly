import { useState } from 'react'
import { Download } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { dateTime, isoDay, saveBlob, words } from '../../lib/format'
import { Button, Empty, Field, Load, Modal, PageHead, Select, Table, Tabs, useAction, useConfirm } from '../../ui'

const blank = { employeeName: '', email: '', position: '', salary: '', department: 'BACKEND', joiningDate: isoDay(), workLocation: '', reportingTo: '' }
export default function Documents() {
  const all = useApi(() => api.documents.history())
  const [kind, setKind] = useState('OFFER_LETTER')
  const [open, setOpen] = useState(false)
  const [f, setF] = useState(blank)
  const [run, busy] = useAction()
  const [ask, confirm] = useConfirm()
  const set = (k) => ({ value: f[k], required: true, onChange: (e) => setF({ ...f, [k]: e.target.value }) })
  const offer = kind === 'OFFER_LETTER'
  const get = (d) => run(d.id, async () => saveBlob(d.fileName || `${d.type}.pdf`, await api.documents.file(d.type, d.id)))
  const make = async (e) => {
    e.preventDefault()
    const { workLocation, reportingTo, ...base } = f
    const body = { ...base, salary: Number(f.salary), department: words(f.department) }
    const d = await run('make', () => (offer ? api.documents.offer(body) : api.documents.appointment({ ...body, workLocation, reportingTo })), 'Letter ready.')
    if (d) { setOpen(false); setF(blank); all.reload() }
  }
  const remove = async (d) => (await ask({ title: 'Delete this letter?', body: `${words(d.type)} for ${d.employeeName}.`, label: 'Delete letter', danger: true })) && (await run(d.id, () => api.documents.remove(d.type, d.id), 'Letter deleted.')) && all.reload()
  const clear = async () => (await ask({ title: 'Delete every letter?', body: `All ${all.data.length} letters are deleted for good.`, label: 'Delete all letters', danger: true })) && (await run('clear', api.documents.clear, 'All letters deleted.')) && all.reload()
  return (
    <>
      <PageHead title="Letters">{all.data?.length > 0 && <Button kind="quiet" onClick={clear}>Delete all</Button>}<Button onClick={() => setOpen(true)}>Write a letter</Button></PageHead>
      <Load of={all} empty={<Empty title="No letters yet">Offer and appointment letters you make are kept here.</Empty>}>
        {(l) => <Table head={['For', 'Letter', 'Position', 'Made by', 'When', '']} rows={[...l].sort((a, b) => String(b.generatedAt).localeCompare(String(a.generatedAt))).map((d) => ({ key: d.id, cells: [<strong>{d.employeeName}</strong>, words(d.type), d.position, d.generatedBy, dateTime(d.generatedAt), <div className="actions"><Button small kind="quiet" busy={busy === d.id} onClick={() => get(d)}><Download size={15} />PDF</Button><Button small kind="quiet" onClick={() => remove(d)}>Delete</Button></div>] }))} />}
      </Load>
      <Modal open={open} onClose={() => setOpen(false)} title="Write a letter" wide>
        <form onSubmit={make}>
          <Tabs value={kind} onChange={setKind} options={[['OFFER_LETTER', 'Offer'], ['APPOINTMENT_LETTER', 'Appointment']]} />
          <div className="row"><Field label="Name" {...set('employeeName')} /><Field label="Email" type="email" {...set('email')} /></div>
          <div className="row"><Field label="Position" {...set('position')} /><Select label="Department" options={['FINANCE', 'HR', 'BACKEND', 'FRONTEND', 'DEVOPS']} {...set('department')} /></div>
          <div className="row"><Field label="Salary, ₹" type="number" min={1} {...set('salary')} /><Field label="Starts on" type="date" {...set('joiningDate')} /></div>
          {!offer && <div className="row"><Field label="Work location" {...set('workLocation')} /><Field label="Reports to" {...set('reportingTo')} /></div>}
          <Button type="submit" busy={busy === 'make'}>Make {offer ? 'offer' : 'appointment'} letter</Button>
        </form>
      </Modal>
      {confirm}
    </>
  )
}
