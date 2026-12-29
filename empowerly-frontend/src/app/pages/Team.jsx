import { useState } from 'react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { words } from '../../lib/format'
import { Avatar, Empty, Load, PageHead, Panel, Tabs } from '../../ui'
import { Corrections } from './Attendance'
import { LeaveAnswers } from './Leave'

const waiting = (of) => of.data?.filter((x) => x.status === 'PENDING').length

/** For anyone with people reporting to them, whatever their role. */
export default function Team() {
  const team = useApi(() => api.team.view())
  const leaves = useApi(() => api.team.leave.all(), [], { every: 60000 })
  const fixes = useApi(() => api.team.fixes(), [], { every: 60000 })
  const [show, setShow] = useState('leave')
  return (
    <>
      <PageHead title="My team" />
      <Load of={team}>
        {(t) => t.members.length ? (
          <>
            <Panel title="Reports to you">
              <ul className="crew">{t.members.map((m) => <li key={m.id}><Avatar name={m.name} /><div><strong>{m.name}</strong><span>{words(m.department)}</span></div></li>)}</ul>
            </Panel>
            <Tabs value={show} onChange={setShow} options={[['leave', 'Leave', waiting(leaves)], ['corrections', 'Corrections', waiting(fixes)]]} />
            {show === 'leave' ? <LeaveAnswers all={leaves} via={api.team.leave} /> : <Corrections all={fixes} onChange={fixes.reload} via={api.team.answerFix} team />}
          </>
        ) : <Empty title="Nobody reports to you yet">HR or an admin can set this on the People page.</Empty>}
      </Load>
    </>
  )
}
