import { lazy, Suspense } from 'react'
import { Link, Navigate, Route, Routes, useLocation } from 'react-router-dom'
import { Idle } from './app/Idle'
import { useAuth } from './lib/providers'
import Catch from './ui/Catch'
import SiteLayout, { ScrollReset } from './site/SiteLayout'
import Home from './site/Home'
import Features from './site/Features'
import HowItWorks from './site/HowItWorks'
import Contact from './site/Contact'
import SignIn from './auth/SignIn'
import SignUp from './auth/SignUp'
import Verify from './auth/Verify'
import Forgot from './auth/Forgot'

const Office = lazy(() => import('./app/Office'))

function Guard({ children }) {
  const { user } = useAuth()
  const { pathname, search } = useLocation()
  return user ? children : <Navigate to="/signin" replace state={{ from: pathname + search }} />
}
const NotFound = () => (
  <div className="page-dusk lost">
    <h1>No room with that number</h1>
    <p>The page may have moved, or the link has a typo.</p>
    <Link className="btn primary" to="/">Back to the entrance</Link>
  </div>
)

export default function App() {
  return (
    <Catch>
      <ScrollReset />
      <Suspense fallback={<div className="opening" aria-label="Loading"><span className="spin" /></div>}>
        <Routes>
          <Route element={<SiteLayout />}>
            <Route index element={<Home />} />
            <Route path="features" element={<Features />} />
            <Route path="how-it-works" element={<HowItWorks />} />
            <Route path="contact" element={<Contact />} />
            <Route path="*" element={<NotFound />} />
          </Route>
          <Route path="signin" element={<SignIn />} />
          <Route path="signup" element={<SignUp />} />
          <Route path="forgot" element={<Forgot />} />
          <Route path="verify" element={<Verify />} />
          <Route path="app/*" element={<Guard><Office /><Idle /></Guard>} />
        </Routes>
      </Suspense>
    </Catch>
  )
}
