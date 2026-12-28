import { useEffect, useState } from 'react'
import { Link, NavLink, Outlet, useLocation } from 'react-router-dom'
import { Menu, X } from 'lucide-react'
import { useAuth } from '../lib/providers'

// The picture is used as a mask, so the logo takes the text colour of wherever it sits.
export const Logo = () => <span className="logo" role="img" aria-label="Empowerly" />

export function ScrollReset() {
  const { pathname, hash, key } = useLocation()
  useEffect(() => {
    if (hash) document.getElementById(hash.slice(1))?.scrollIntoView()
    else window.scrollTo(0, 0)
  }, [pathname, hash, key])
  return null
}

export default function SiteLayout() {
  const { user } = useAuth()
  const [open, setOpen] = useState(false)
  const { pathname } = useLocation()
  useEffect(() => setOpen(false), [pathname])
  return (
    <div className="site">
      <a className="skip" href="#main">Skip to content</a>
      <nav className={`site-nav ${open ? 'open' : ''}`} aria-label="Main">
        <Link to="/" className="brand"><Logo /></Link>
        <button type="button" className="icon-btn burger" aria-expanded={open} aria-label={open ? 'Close menu' : 'Open menu'} onClick={() => setOpen(!open)}>
          {open ? <X /> : <Menu />}
        </button>
        <div className="links">
          <NavLink to="/features">Features</NavLink>
          <NavLink to="/how-it-works">How it works</NavLink>
          <NavLink to="/contact">Contact</NavLink>
          {user ? (
            <Link to="/app" className="btn primary">Open the app</Link>
          ) : (
            <>
              <NavLink to="/signin">Sign in</NavLink>
              <Link to="/signup" className="btn primary">Create account</Link>
            </>
          )}
        </div>
      </nav>
      <main id="main"><Outlet /></main>
      <footer className="site-foot">
        <div>
          <Link to="/" className="brand"><Logo /></Link>
          <p>Attendance, leave, pay, reviews and conversation for one company, in one place.</p>
        </div>
        <ul>
          <li><Link to="/features">Features</Link></li>
          <li><Link to="/how-it-works">How it works</Link></li>
          <li><Link to="/#new">What’s new</Link></li>
          <li><Link to="/contact">Contact</Link></li>
        </ul>
        <ul>
          <li><Link to="/signin">Sign in</Link></li>
          <li><Link to="/signup">Create account</Link></li>
          <li>Open source, MIT licence</li>
        </ul>
      </footer>
    </div>
  )
}
