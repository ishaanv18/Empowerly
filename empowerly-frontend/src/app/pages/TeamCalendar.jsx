import { useSearchParams } from 'react-router-dom'
import { ChevronLeft, ChevronRight } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { date, isoDay, monthName, workingDays } from '../../lib/format'
import { Avatar, Empty, Load, PageHead, Panel, Status } from '../../ui'

const first = (name) => (name || 'Someone').split(' ')[0]

/** Who is away, without the type of leave or the reason. The month is in the address, so other pages can link to it. */
export default function TeamCalendar() {
  const { user } = useAuth()
  const [params, setParams] = useSearchParams()
  const asked = /^\d{4}-(0[1-9]|1[0-2])$/.test(params.get('month')) ? params.get('month') : isoDay().slice(0, 7)
  const [y, m] = asked.split('-').map(Number)
  const move = (d) => setParams({ month: isoDay(new Date(y, m - 1 + d, 1)).slice(0, 7) }, { replace: true })
  const away = useApi(() => api.team.calendar(y, m), [asked])
  const cal = useApi(() => api.calendar.view())
  const lead = (new Date(y, m - 1, 1).getDay() + 6) % 7
  return (
    <>
      <PageHead title="Team calendar" note={user.role === 'EMPLOYEE' ? 'When you and your teammates are away. Requests still waiting only show to the person who asked, their manager and HR.' : 'When people are away, for the whole company.'}>
        <button type="button" className="icon-btn" aria-label="Previous month" onClick={() => move(-1)}><ChevronLeft /></button>
        <strong className="month" aria-live="polite">{monthName(m, y)}</strong>
        <button type="button" className="icon-btn" aria-label="Next month" onClick={() => move(1)}><ChevronRight /></button>
      </PageHead>
      <Load of={cal}>
        {(c) => (
          <Load of={away}>
            {(list) => (
              <>
                <div className="cal who-away">
                  {['Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat', 'Sun'].map((d) => <b key={d}>{d}</b>)}
                  {Array.from({ length: lead }, (_, i) => <span key={`x${i}`} />)}
                  {Array.from({ length: new Date(y, m, 0).getDate() }, (_, i) => {
                    const key = isoDay(new Date(y, m - 1, i + 1))
                    const holiday = c.holidays.find((h) => h.date === key)
                    const off = !workingDays(c, key, key)
                    const out = off ? [] : list.filter((a) => a.start <= key && a.end >= key)
                    return (
                      <div key={key} className={`${off ? 'off' : ''} ${holiday ? 'holiday' : ''} ${key === isoDay() ? 'now' : ''}`}>
                        <em>{i + 1}</em>
                        {holiday && <span>{holiday.name}</span>}
                        {out.slice(0, 3).map((a) => <span key={a.personId} className={`chip ${a.waiting ? 'waiting' : ''}`} title={a.waiting ? `${a.name}, waiting for an answer` : a.name}>{first(a.name)}</span>)}
                        {out.length > 3 && <span>{out.length - 3} more</span>}
                        {out.length > 0 && <strong className={`count ${out.every((a) => a.waiting) ? 'waiting' : ''}`}>{out.length}</strong>}
                      </div>
                    )
                  })}
                </div>
                <p className="key"><span><i className="chip" />Away</span><span><i className="chip waiting" />Waiting for an answer</span><span><i className="holiday" />Holiday</span></p>
                <Panel title="Away this month">
                  {list.length ? (
                    <ul className="crew">
                      {list.map((a, i) => <li key={i}><Avatar name={a.name || '?'} /><div><strong>{a.name}</strong><span>{date(a.start)}{a.end !== a.start && ` to ${date(a.end)}`}</span></div>{a.waiting && <Status value="PENDING" label="Waiting" />}</li>)}
                    </ul>
                  ) : <Empty title="Nobody is away">Approved leave shows up here.</Empty>}
                </Panel>
              </>
            )}
          </Load>
        )}
      </Load>
    </>
  )
}
