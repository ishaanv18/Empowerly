import { memo } from 'react'
import { Link } from 'react-router-dom'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth } from '../../lib/providers'
import { hourOf, words } from '../../lib/format'
import { Load, PageHead } from '../../ui'
import { useNow } from '../DayLine'

const FLOORS = ['FINANCE', 'HR', 'BACKEND', 'FRONTEND', 'DEVOPS', null]
const SAYS = { IN: 'In', CALL: 'In a call', AWAY: 'Away' }

/** One person's window. Curtains, light and figure are always drawn, so a change slides instead of jumping. */
const Pane = memo(function Pane({ id, name, department, state, mine }) {
  return (
    <Link className={`pane is-${state.toLowerCase()} ${mine ? 'mine' : ''}`} to={mine ? '/app' : '/app/chat'} state={mine ? undefined : { who: { id, name, dept: department } }}
      aria-label={mine ? `You, ${SAYS[state]}. Open Today` : `${name}, ${SAYS[state]}. Send a message`} title={name}>
      <svg viewBox="0 0 92 70" aria-hidden="true">
        <rect className="glass" width="92" height="70" />
        <g className="who-in">
          {state === 'CALL'
            ? <path d="M18 12h56v36H18zM42 48h8v8h-8zM28 56h36v4H28z" />
            : <><circle cx="46" cy="30" r="10" /><path d="M24 70c0-17 9-26 22-26s22 9 22 26z" /></>}
          {state === 'CALL' && <g fill="#6fe0ff"><circle cx="46" cy="25" r="6" /><path d="M34 44c0-8 5-12 12-12s12 4 12 12z" /></g>}
        </g>
        <path className="cloth" d="M0 0h46v70H0z" />
        <path className="cloth right" d="M46 0h46v70H46z" />
      </svg>
      <strong>{mine ? 'You' : name}</strong><span>{SAYS[state]}</span>
    </Link>
  )
})

export default function LiveOffice() {
  const { user } = useAuth()
  const h = hourOf(useNow())
  const seats = useApi(() => api.team.office(), [], { every: 20000 })
  const count = (s) => seats.data?.filter((p) => p.state === s).length
  const dark = h < 5 || h >= 20
  // The sun crosses from 5 to 20, the moon through the night
  const across = dark ? ((h + 4) % 24) / 9 : (h - 5) / 15
  return (
    <>
      <PageHead title="The office" note={seats.data ? `${count('IN')} in, ${count('CALL')} in a call, ${count('AWAY')} away. Press a window to send a message.` : 'Who is in right now.'} />
      <Load of={seats}>
        {(l) => (
          <div className={`scene ${dark ? 'late-hour' : h < 10 ? 'dawn-hour' : h < 16 ? 'noon-hour' : 'dusk-hour'}`}>
            <i className="orb" style={{ left: `${8 + across * 84}%` }} aria-hidden="true" />
            <div className="tower">
              <svg viewBox="0 0 940 56" preserveAspectRatio="xMidYMax meet" aria-hidden="true"><path fill="#181b48" d="M120 22h110v34H120zM150 8h34v14h-34z" /><path fill="#10123a" d="M758 0h5v56h-5zM738 12h45v4h-45zM746 24h29v4h-29z" /></svg>
              <div className="floors">
                {FLOORS.map((d) => [d, l.filter((p) => (p.department || null) === d)]).filter(([, ps]) => ps.length).map(([d, ps]) => (
                  <section className="floor" key={d || 'none'}>
                    <h2>{d ? words(d) : 'No department'}<span>{ps.filter((p) => p.state !== 'AWAY').length} of {ps.length} in</span></h2>
                    <div className="panes">{ps.map((p) => <Pane key={p.id} {...p} mine={p.id === user.id} />)}</div>
                  </section>
                ))}
              </div>
              <div className="entrance" aria-hidden="true"><i /></div>
            </div>
            <div className="street-line" />
          </div>
        )}
      </Load>
      {seats.data?.length === 1 && user.role === 'EMPLOYEE' && <p>Your team’s windows show here once HR sets who you report to.</p>}
      <p>This page only ever shows in, away or in a call. Times, leave and reasons stay private.</p>
    </>
  )
}
