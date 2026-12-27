import { Link } from 'react-router-dom'
import { Logo } from '../site/SiteLayout'
import Building, { WINDOWS } from '../site/Building'
import { hourOf } from '../lib/format'

const partOfDay = (h) => (h < 5 || h >= 21 ? 'night' : h < 10 ? 'dawn' : h < 12 ? 'morning' : h < 16 ? 'noon' : h < 19 ? 'late' : 'dusk')

/** The street outside, at the visitor's own time of day. `progress` (0 to 1) lights the building instead. */
export default function AuthShell({ title, note, progress, children }) {
  const h = hourOf(new Date())
  return (
    <div className="auth">
      <main>
        <Link to="/" className="brand"><Logo /></Link>
        <div className="auth-form">
          <h1>{title}</h1>
          {note && <p>{note}</p>}
          {children}
        </div>
      </main>
      <aside className={`at-${partOfDay(h)}`} aria-hidden="true">
        <div className="sun" />
        <Building hour={h} count={progress === undefined ? undefined : Math.round(progress * WINDOWS)} you={progress === 1} />
      </aside>
    </div>
  )
}
