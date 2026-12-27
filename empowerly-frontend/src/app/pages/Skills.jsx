import { ExternalLink } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { date } from '../../lib/format'
import { Button, Empty, Load, Meter, PageHead, Panel, useAction } from '../../ui'

// The links come from an AI answer, so only plain web addresses become clickable.
const safe = (u) => /^https?:\/\//i.test(u || '')

export default function Skills() {
  const plans = useApi(() => api.skills.mine())
  const [run, busy] = useAction()
  const make = async () => (await run('make', api.skills.generate, 'Your new plan is ready.')) && plans.reload()
  const tick = async (s) => (await run(s, () => api.skills.complete(s))) && plans.reload()
  const [now, ...older] = plans.data || []
  return (
    <>
      <PageHead title="Skills" note="A plan drawn from your role and department by AI. Check course links before you rely on them."><Button onClick={make} busy={busy === 'make'}>{now ? 'Make a new plan' : 'Make my plan'}</Button></PageHead>
      <Load of={plans} empty={<Empty title="No plan yet">Make one and it will suggest skills and free courses.</Empty>}>
        {() => (
          <>
            <Panel title={`${now.completedSkills.length} of ${now.suggestedSkills.length} done`}>
              <Meter value={now.completedSkills.length} max={now.suggestedSkills.length} label="Plan progress" />
              <ul className="skills">
                {now.suggestedSkills.map((s) => {
                  const done = now.completedSkills.includes(s)
                  return <li key={s} className={done ? 'done' : ''}><span>{s}</span>{!done && now.status === 'ACTIVE' && <Button small kind="quiet" busy={busy === s} onClick={() => tick(s)}>Mark done</Button>}</li>
                })}
              </ul>
            </Panel>
            <Panel title="Courses">
              <ul className="courses">
                {now.recommendedCourses.map((c, i) => (
                  <li key={i}><strong>{c.title}</strong><span>{[c.platform, c.level, c.duration].filter(Boolean).join(', ')}</span><p>{c.description}</p>{safe(c.url) && <a href={c.url} target="_blank" rel="noopener noreferrer">Open course <ExternalLink size={14} /></a>}</li>
                ))}
              </ul>
            </Panel>
            {older.length > 0 && <Panel title="Earlier plans"><ul className="list">{older.map((p) => <li key={p.id}><div><strong>{date(p.generatedAt)}</strong><span>{p.suggestedSkills.join(', ')}</span></div><span>{p.completedSkills.length}/{p.suggestedSkills.length}</span></li>)}</ul></Panel>}
          </>
        )}
      </Load>
    </>
  )
}
