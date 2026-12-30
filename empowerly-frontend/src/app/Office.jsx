import { useEffect, useMemo, useState } from 'react'
import { Navigate, NavLink, Route, Routes, useLocation } from 'react-router-dom'
import { AnimatePresence, motion } from 'motion/react'
import {
  Banknote, BarChart3, BookOpen, Building2, CalendarCheck, CalendarDays, CalendarRange, ClipboardCheck, Clock, FileText, Home, Inbox, KeyRound, LogOut, Mail, Megaphone, Menu, MessageCircle, MessageSquareText, Moon, Newspaper, ScrollText, ShieldAlert, Star, Sun, Users, Video, Wallet, X,
} from 'lucide-react'
import '../styles/app.css'
import { useAuth, useTheme, useToast } from '../lib/providers'
import { useApi } from '../lib/useApi'
import { api } from '../lib/api'
import { words } from '../lib/format'
import { Avatar } from '../ui'
import { Logo } from '../site/SiteLayout'
import Catch from '../ui/Catch'
import Assistant from './Assistant'
import Today from './pages/Today'
import Account from './pages/Account'
import { MyAttendance, TeamAttendance } from './pages/Attendance'
import { LeaveRequests, MyLeave } from './pages/Leave'
import { MyPayslips, PayrollRuns, Salaries } from './pages/Payroll'
import { MyReviews, ReviewCycles } from './pages/Reviews'
import Skills from './pages/Skills'
import Wall from './pages/Wall'
import Chat from './pages/Chat'
import Meetings from './pages/Meetings'
import MeetingRoom from './pages/MeetingRoom'
import { FeedbackInbox, MyFeedback } from './pages/Feedback'
import { ContactMessages, People } from './pages/People'
import Documents from './pages/Documents'
import Calendar from './pages/Calendar'
import Announcements from './pages/Announcements'
import LiveOffice from './pages/LiveOffice'
import Reports from './pages/Reports'
import Team from './pages/Team'
import TeamCalendar from './pages/TeamCalendar'
import { BellButton, useBell } from './Bell'
import { AuditLog, Security } from './pages/Security'

const ALL = ['EMPLOYEE', 'HR', 'ADMIN']
const STAFF = ['HR', 'ADMIN']
const ROOMS = [
  ['My work', [
    ['', 'Today', Home, Today, ALL],
    ['attendance', 'Attendance', Clock, MyAttendance, ALL],
    ['leave', 'Leave', CalendarDays, MyLeave, ALL],
    ['payslips', 'Payslips', Wallet, MyPayslips, ALL],
    ['team', 'My team', Users, Team, ALL],
    ['reviews', 'My reviews', Star, MyReviews, ALL],
    ['skills', 'Skills', BookOpen, Skills, ALL],
    ['account', 'Your account', KeyRound, Account, ALL],
  ]],
  ['Together', [
    ['announcements', 'Announcements', Newspaper, Announcements, ALL],
    ['office', 'The office', Building2, LiveOffice, ALL],
    ['team-calendar', 'Team calendar', CalendarRange, TeamCalendar, ALL],
    ['chat', 'Chat', MessageCircle, Chat, ALL],
    ['meetings', 'Meetings', Video, Meetings, ALL],
    ['wall', 'Wall', Megaphone, Wall, ALL],
    ['feedback', 'Feedback', MessageSquareText, MyFeedback, ALL],
  ]],
  ['Manage', [
    ['people', 'People', Users, People, STAFF],
    ['team-attendance', 'Team attendance', Clock, TeamAttendance, STAFF],
    ['leave-requests', 'Leave requests', CalendarDays, LeaveRequests, STAFF],
    ['calendar', 'Work calendar', CalendarCheck, Calendar, STAFF],
    ['payroll', 'Payroll', Banknote, PayrollRuns, STAFF],
    ['reports', 'Reports', BarChart3, Reports, STAFF],
    ['salaries', 'Salaries', Wallet, Salaries, ['HR']],
    ['review-cycles', 'Review cycles', ClipboardCheck, ReviewCycles, STAFF],
    ['documents', 'Letters', FileText, Documents, STAFF],
    ['feedback-inbox', 'Feedback inbox', Inbox, FeedbackInbox, STAFF],
    ['contact-messages', 'Contact messages', Mail, ContactMessages, ['ADMIN']],
    ['security', 'Security', ShieldAlert, Security, STAFF],
    ['audit', 'Audit log', ScrollText, AuditLog, STAFF],
  ]],
]

export default function Office() {
  const { user, signOut } = useAuth()
  const { theme, toggle } = useTheme()
  const toast = useToast()
  const [leaving, setLeaving] = useState(false)
  const { pathname } = useLocation()
  const [open, setOpen] = useState(false)
  const unread = useApi(() => api.chat.unread(), [user.id], { every: 20000 })
  useEffect(() => { setOpen(false); unread.reload() }, [pathname]) // eslint-disable-line react-hooks/exhaustive-deps
  useEffect(() => {
    window.addEventListener('empowerly:read', unread.reload)
    return () => window.removeEventListener('empowerly:read', unread.reload)
  }, [unread.reload])
  const bell = useBell(user.id)
  const team = useApi(() => api.team.view(), [user.id, pathname === '/app'])
  const hasTeam = team.data?.members?.length > 0
  const groups = useMemo(() => ROOMS.map(([g, items]) => [g, items.filter((i) => i[4].includes(user.role))]).filter(([, i]) => i.length), [user.role])
  // Signing out doesn't check anyone out, so say it. A slow server never holds up signing out.
  const leave = async () => {
    setLeaving(true)
    const rec = await Promise.race([api.attendance.today().catch(() => null), new Promise((r) => setTimeout(r, 1500))])
    api.security.signedOut().catch(() => {})
    signOut()
    if (rec?.status === 'CHECKED_IN') toast('You’re signed out, but still checked in. Sign in and press Check out when your work day ends.', 'long')
    else toast('You’re signed out. See you soon.')
  }
  // Meetings fill the screen, so the room sits outside the shell.
  if (/^\/app\/room\//.test(pathname))
    return <div className="app night"><Routes><Route path="room/:link" element={<MeetingRoom />} /></Routes></div>

  return (
    <div className={`app ${theme === 'night' ? 'night' : ''}`}>
      <a className="skip" href="#room">Skip to content</a>
      <div className="topbar">
        <button type="button" className="icon-btn" aria-label={open ? 'Close menu' : 'Open menu'} aria-expanded={open} onClick={() => setOpen(!open)}>{open ? <X /> : <Menu />}</button>
        <span className="brand"><Logo /></span>
        <BellButton bell={bell} />
      </div>
      <aside className={`side ${open ? 'open' : ''}`}>
        <div className="side-top"><NavLink to="/" className="brand"><Logo /></NavLink><BellButton bell={bell} /></div>
        <nav aria-label="App">
          {groups.map(([g, items]) => (
            <div key={g}>
              <h2>{g}</h2>
              {items.filter(([path]) => path !== 'team' || hasTeam).map(([path, label, Icon]) => (
                <NavLink key={path} to={`/app${path && `/${path}`}`} end={!path}>
                  {({ isActive }) => (
                    <>
                      {isActive && <motion.i layoutId="here" transition={{ type: 'spring', stiffness: 480, damping: 40 }} />}
                      <Icon size={18} aria-hidden="true" /><span>{label}</span>
                      {path === 'chat' && unread.data?.count > 0 && <b aria-label={`${unread.data.count} unread`}>{unread.data.count}</b>}
                    </>
                  )}
                </NavLink>
              ))}
            </div>
          ))}
        </nav>
        <div className="me">
          <Avatar name={user.name} />
          <div><strong>{user.name}</strong><span>{words(user.role)}, {words(user.department)}</span></div>
          <button type="button" className="icon-btn" onClick={toggle} aria-label={theme === 'day' ? 'Switch to night' : 'Switch to day'}>{theme === 'day' ? <Moon size={18} /> : <Sun size={18} />}</button>
          <button type="button" className="icon-btn" disabled={leaving} onClick={leave} aria-label="Sign out"><LogOut size={18} /></button>
        </div>
      </aside>
      <main id="room">
        <AnimatePresence mode="wait" initial={false}>
          <motion.div key={pathname} initial={{ opacity: 0, y: 12 }} animate={{ opacity: 1, y: 0 }} transition={{ duration: 0.25 }}>
            <Catch><Routes>
              {groups.flatMap(([, items]) => items).map(([path, , , Page]) => <Route key={path} path={path || '/'} element={<Page />} />)}
              <Route path="*" element={<Navigate to="/app" replace />} />
            </Routes></Catch>
          </motion.div>
        </AnimatePresence>
      </main>
      <Catch quiet><Assistant /></Catch>
      {bell.list}
    </div>
  )
}
