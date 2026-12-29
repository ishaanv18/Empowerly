/**
 * A stand-in for the Spring Boot backend, for trying the frontend without Java, MongoDB, email or AI keys.
 * It answers the same routes with the same JSON shapes and rules. Everything lives in memory and resets on restart.
 * Run: npm run mock   then   npm run dev
 */
import http from 'node:http'
import { createHmac, randomBytes } from 'node:crypto'
import { WebSocketServer } from 'ws'

const PORT = 8080
const ORIGINS = ['http://localhost:5173', 'http://localhost:3000']
const id = () => randomBytes(12).toString('hex')
const p2 = (n) => String(n).padStart(2, '0')
const day = (d) => `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`
const stamp = (d = new Date()) => `${day(d)}T${p2(d.getHours())}:${p2(d.getMinutes())}:${p2(d.getSeconds())}`
const ago = (days, h = 10, m = 0) => { const d = new Date(); d.setDate(d.getDate() - days); d.setHours(h, m, 0, 0); return d }
const fail = (msg, status = 400) => Object.assign(new Error(msg), { status })
/** The real backend turns unhandled errors into an empty 403. */
const blank403 = () => Object.assign(new Error(''), { status: 403, empty: true })

const db = { users: [], att: [], leaves: [], bal: [], runs: [], entries: [], slips: [], pay: [], cycles: [], reviews: [], conv: [], msgs: [], meets: [], posts: [], skills: [], feedback: [], docs: [], audit: [], alerts: [], contact: [], otp: {}, ai: {} }
const U = (i) => db.users.find((u) => u.id === i)
const log = (u, action, entityType, entityId, description, status = 'SUCCESS') => db.audit.unshift({ id: id(), userId: u?.id || 'SYSTEM', userName: u?.name || 'Unknown', userRole: u?.role || 'EMPLOYEE', action, entityType, entityId, description, details: null, timestamp: stamp(), status, errorMessage: null })
const mkUser = (name, email, department, role, n) => { const u = { id: id(), name, email, password: 'Demo@1234', dateOfBirth: '1996-04-12', department, role, verified: true, active: true, createdAt: stamp(ago(n)) }; db.users.push(u); return u }
const balOf = (u, year = new Date().getFullYear()) => { let b = db.bal.find((x) => x.uid === u.id && x.year === year); if (!b) db.bal.push((b = { id: id(), uid: u.id, year, casualLeaveTotal: 10, casualLeaveUsed: 0, sickLeaveTotal: 7, sickLeaveUsed: 0, paidLeaveTotal: 5, paidLeaveUsed: 0 })); return b }
const KEY = { CASUAL_LEAVE: 'casual', SICK_LEAVE: 'sick', PAID_LEAVE: 'paid' }
const settle = (a) => { const h = (new Date(a.checkOutTime) - new Date(a.checkInTime)) / 36e5; a.totalWorkHours = h; a.durationMinutes = Math.floor(h * 60); a.isOvertime = h > 8; a.overtimeMinutes = h > 8 ? Math.floor((h - 8) * 60) : 0; a.attendanceStatus = h < 4 ? 'HALF_DAY' : a.isLate ? 'LATE' : 'PRESENT'; a.status = 'CHECKED_OUT' }
// Same counting as PayrollService.countDays
const EVERY = [1, 2, 3, 4, 5]; const WEEK = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY']
db.daysOff = { SATURDAY: EVERY, SUNDAY: EVERY }; db.holidays = []
const calOut = () => ({ daysOff: db.daysOff, holidays: [...db.holidays].sort((a, b) => a.date.localeCompare(b.date)) })
const workDays = (r) => { const out = []; for (let d = new Date(r.year, r.month - 1, 1); d.getMonth() === r.month - 1; d.setDate(d.getDate() + 1)) if (!db.daysOff[WEEK[d.getDay()]]?.includes(Math.ceil(d.getDate() / 7)) && !db.holidays.some((h) => h.date === day(d))) out.push(day(d)); return out }
const countDays = (u, r) => { const c = { workingDays: 0, presentDays: 0, halfDays: 0, paidLeaves: 0, unpaidLeaves: 0, missingDays: 0 }; for (const d of workDays(r)) { c.workingDays++; const l = db.leaves.find((x) => x.employeeId === u.id && x.status === 'APPROVED' && x.startDate <= d && d <= x.endDate); const a = db.att.find((x) => x.uid === u.id && x.date === d); if (l) c[l.isUnpaid ? 'unpaidLeaves' : 'paidLeaves']++; else if (a) c[a.attendanceStatus === 'HALF_DAY' ? 'halfDays' : 'presentDays']++; else if (d < day(new Date())) c.missingDays++ } const m = `${r.year}-${String(r.month).padStart(2, '0')}`; c.overtimeHours = Math.round(db.att.filter((a) => a.uid === u.id && a.date.startsWith(m)).reduce((n, a) => n + (a.overtimeMinutes || 0), 0) / 6) / 10; return c }
const calc = (e, s) => { e.grossSalary = e.basicSalary + Object.values(e.allowances).reduce((a, b) => a + b, 0); e.deductions = { Tax: e.grossSalary * s.taxPercentage / 100, PF: e.basicSalary * s.pfPercentage / 100 }; const dayPay = e.workingDays > 0 ? e.basicSalary / e.workingDays : 0; if (e.unpaidLeaves > 0) e.deductions.UnpaidLeave = dayPay * e.unpaidLeaves; if (e.halfDays > 0) e.deductions.HalfDays = dayPay / 2 * e.halfDays; if (e.penalties > 0) e.deductions.Penalties = e.penalties; e.netSalary = e.grossSalary - Object.values(e.deductions).reduce((a, b) => a + b, 0) }
const fill = (r) => { let n = 0, t = 0; db.entries = db.entries.filter((e) => e.payrollId !== r.id); for (const u of db.users) { const s = db.pay.find((x) => x.employeeId === u.id); if (!s) continue; const e = { id: id(), payrollId: r.id, employeeId: u.id, employeeName: u.name, basicSalary: s.basicSalary, allowances: { HRA: s.hra, DA: s.da, Travel: s.travelAllowance, Medical: s.medicalAllowance }, ...countDays(u, r), penalties: 0, notes: null, status: 'GENERATED' }; calc(e, s); db.entries.push(e); n++; t += e.netSalary } r.totalEmployees = n; r.totalAmount = t }
const issue = (r) => db.entries.filter((e) => e.payrollId === r.id).forEach((e) => { e.status = 'APPROVED'; const { id: _, payrollId, penalties, notes, status, missingDays, ...rest } = e; db.slips.unshift({ id: id(), ...rest, month: r.month, year: r.year, generatedAt: stamp(), pdfUrl: null }) })
const mkRun = (month, year, u) => { const r = { id: id(), month, year, status: 'DRAFT', createdBy: u.id, totalEmployees: 0, totalAmount: 0, generatedAt: stamp(), hrNotes: '', adminNotes: null, rejectionReason: null }; db.runs.unshift(r); return r }
const runOut = (r) => ({ ...r, createdByName: U(r.createdBy)?.name, approvedByName: U(r.approvedBy)?.name })
const cycOut = (c) => { const rs = db.reviews.filter((r) => r.cycleId === c.id); return { ...c, createdByName: U(c.createdBy)?.name, totalReviews: rs.length, submittedReviews: rs.filter((r) => r.status === 'SUBMITTED').length, approvedReviews: rs.filter((r) => r.status === 'APPROVED').length } }
const revOut = (r) => ({ ...r, employeeName: U(r.employeeId)?.name || 'Unknown', cycleName: db.cycles.find((c) => c.id === r.cycleId)?.name })
const meetOut = (m) => ({ ...m, hostName: U(m.hostId)?.name, participants: m.people.map((p) => ({ ...p, userName: U(p.userId)?.name })), people: undefined, activeParticipantCount: m.people.filter((p) => p.status === 'JOINED').length })
const leaveOut = (l) => ({ ...l, userName: U(l.employeeId)?.name, userEmail: U(l.employeeId)?.email, department: U(l.employeeId)?.department })
const mkCycle = (b, u) => { const c = { id: id(), name: b.name, startDate: b.startDate, endDate: b.endDate, status: 'DRAFT', createdBy: u.id, createdAt: stamp() }; db.cycles.unshift(c); (b.targetScope === 'SPECIFIC' && b.targetEmployeeIds?.length ? b.targetEmployeeIds : db.users.map((x) => x.id)).forEach((e) => db.reviews.push({ id: id(), employeeId: e, cycleId: c.id, status: 'PENDING', employeeRatings: null, hrRatings: null, finalScore: null, createdAt: stamp() })); return c }
const say = (from, to, content, when = stamp()) => { let c = db.conv.find((x) => x.ids.includes(from) && x.ids.includes(to)); if (!c) db.conv.push((c = { id: id(), ids: [from, to], unread: {} })); const m = { id: id(), senderId: from, receiverId: to, conversationId: c.id, content, timestamp: when, read: false, deletedForEveryone: false, deletedForUsers: [] }; db.msgs.push(m); c.lastMessage = content; c.lastMessageTime = when; c.unread[to] = (c.unread[to] || 0) + 1; return m }

// Sample company
const emp = mkUser('Asha Rao', 'employee@demo.test', 'BACKEND', 'EMPLOYEE', 300)
const hr = mkUser('Kabir Mehta', 'hr@demo.test', 'HR', 'HR', 420)
const admin = mkUser('Noor Khan', 'admin@demo.test', 'FINANCE', 'ADMIN', 500)
const dev = mkUser('Tomas Silva', 'tomas@demo.test', 'DEVOPS', 'EMPLOYEE', 120)
const fe = mkUser('Mei Lin', 'mei@demo.test', 'FRONTEND', 'EMPLOYEE', 60)
for (const [i, u] of [emp, hr, dev, fe].entries()) {
  for (let n = 1; n < 45; n++) {
    const d = ago(n, 9, (n * 7 + i * 13) % 50)
    if ([0, 6].includes(d.getDay())) continue
    if ((n + i) % 9 === 0) d.setHours(10, 24)
    const out = new Date(d); out.setHours((n + i) % 11 === 0 ? 12 : 17 + (n % 3), 35)
    const a = { id: id(), uid: u.id, date: day(d), checkInTime: stamp(d), checkOutTime: stamp(out), isLate: d.getHours() >= 10, createdAt: stamp(d) }
    settle(a); db.att.push(a)
  }
  db.pay.push({ id: id(), employeeId: u.id, basicSalary: 62000 + i * 9000, hra: 14000, da: 5000, travelAllowance: 3000, medicalAllowance: 2000, otherAllowances: 0, taxPercentage: 10, pfPercentage: 12, effectiveFrom: day(ago(200)), effectiveTo: null })
}
balOf(emp).casualLeaveUsed = 3
const mkLeave = (u, t, a, b, reason, status, x = {}) => db.leaves.unshift({ id: id(), employeeId: u.id, leaveType: t, startDate: day(ago(a)), endDate: day(ago(b)), numberOfDays: a - b + 1, reason, status, isUnpaid: false, hrRemarks: null, createdAt: stamp(ago(5)), ...x })
mkLeave(emp, 'CASUAL_LEAVE', 40, 38, 'Family wedding', 'APPROVED', { hrRemarks: 'Enjoy it', approvedBy: hr.name })
mkLeave(dev, 'SICK_LEAVE', -2, -3, 'Dental surgery', 'PENDING'); mkLeave(fe, 'PAID_LEAVE', -10, -14, 'Trip home', 'PENDING')
for (const back of [2, 1]) { const d = new Date(); d.setDate(1); d.setMonth(d.getMonth() - back); const r = mkRun(d.getMonth() + 1, d.getFullYear(), hr); fill(r); Object.assign(r, { status: 'APPROVED', approvedBy: admin.id, approvedAt: stamp() }); issue(r) }
{ const c = mkCycle({ name: 'Year-end review', startDate: stamp(ago(5)), endDate: stamp(ago(-9)) }, hr); c.status = 'ACTIVE'; Object.assign(db.reviews.find((r) => r.employeeId === dev.id), { status: 'SUBMITTED', employeeRatings: { Communication: 4, Teamwork: 5, TechnicalSkills: 4, Attendance: 3, ProblemSolving: 5 }, achievements: 'Moved the build to containers.', challenges: 'Too many late pages.', goals: 'Fewer alerts, better runbooks.', employeeComment: '', submittedAt: stamp() }) }
say(hr.id, emp.id, 'Morning! Are you free at 11 for a quick catch-up?', stamp(ago(1, 9, 40))); say(emp.id, hr.id, 'Yes, see you then.', stamp(ago(1, 9, 44))); say(dev.id, emp.id, 'Deploy is green.', stamp(ago(0, 0, 5)))
db.meets.push({ id: id(), title: 'Sprint planning', description: 'Pick the next two weeks of work.', hostId: hr.id, scheduledTime: stamp(new Date(Date.now() + 5e6)), duration: 45, status: 'SCHEDULED', meetingLink: randomBytes(6).toString('hex'), createdAt: stamp(), people: [emp, dev].map((u) => ({ userId: u.id, status: 'INVITED', joinedAt: null })) })
const mkPost = (u, content, category, likes = [], comments = []) => db.posts.push({ id: id(), authorId: u.id, authorName: u.name, authorRole: u.role, content, category, likes: likes.map((x) => x.id), comments, createdAt: stamp(ago(db.posts.length, 15)), isHRPost: u.role !== 'EMPLOYEE' })
mkPost(fe, 'Our new onboarding flow went live, and nobody had to stay late for it.', 'ACHIEVEMENT', [emp, dev, hr], [{ userId: dev.id, userName: dev.name, content: 'Smoothest release yet.', createdAt: stamp() }])
mkPost(hr, 'The office closes early on Friday. Enjoy the long weekend.', 'ANNOUNCEMENT', [emp]); mkPost(dev, 'Learned that half our alerts were one missing index.', 'LEARNING', [fe]); mkPost(emp, 'Small steps every day still cross the whole floor.', 'QUOTE')
const mkFeed = (subject, content, category, x = {}) => { const f = { id: id(), subject, content, category, status: 'PENDING', submittedAt: stamp(), isVisibleToEmployees: true, autoHideDate: stamp(ago(-1)), anonymousToken: randomBytes(8).toString('hex').toUpperCase(), publicReplies: [], privateReply: null, ...x }; db.feedback.unshift(f); return f }
mkFeed('Quiet space', 'The open floor gets loud after lunch. Could one room stay quiet?', 'WORKPLACE'); mkFeed('Gym discount', 'Is the gym benefit coming back?', 'BENEFITS', { status: 'REVIEWED', publicReplies: [{ repliedBy: hr.name, content: 'Yes, from next month.', repliedAt: stamp(), isPublic: true }] })
db.alerts.push({ id: id(), userId: dev.id, userName: dev.name, alertType: 'MULTIPLE_FAILURES', severity: 'CRITICAL', description: 'Five failed sign-ins within fifteen minutes', detectedAt: stamp(), status: 'NEW' })
log(admin, 'PAYROLL_APPROVE', 'PAYROLL', '1', 'Payroll approved'); log(hr, 'CYCLE_PUBLISH', 'REVIEW_CYCLE', '1', 'Performance review cycle published: Year-end review'); log(dev, 'LOGIN', 'USER', dev.id, 'Failed login attempt: Invalid password', 'FAILURE')

const b64 = (o) => Buffer.from(JSON.stringify(o)).toString('base64url')
const session = (u) => ({ token: `${b64({ alg: 'none' })}.${b64({ sub: u.id, iat: Math.floor(Date.now() / 1000), exp: Math.floor(Date.now() / 1000) + 86400 })}.mock`, type: 'Bearer', id: u.id, name: u.name, email: u.email, role: u.role, department: u.department, message: null })
const code = (email) => { db.otp[email] = '123456'; console.log(`  Code for ${email}: 123456`) }
const find = (list, i) => db[list].find((x) => x.id === i) || (() => { throw blank403() })()
const today = (u) => db.att.find((a) => a.uid === u.id && a.date === day(new Date()))
const staff = (u) => { if (u?.role !== 'HR' && u?.role !== 'ADMIN') throw blank403() }
const boss = (u) => { if (u?.role !== 'ADMIN') throw blank403() }
const open = ({ password, mfa, pending, spare, lastStep, before, ...u }) => ({ ...u, mfaEnabled: !!mfa })
// Two-step sign-in and password reset, following MfaService and PasswordResetService
const totp = (secret, step) => { const n = Buffer.alloc(8); n.writeBigInt64BE(BigInt(step)); const h = createHmac('sha1', secret).update(n).digest(); return String((h.readUInt32BE(h[19] & 15) & 0x7fffffff) % 1e6).padStart(6, '0') }
const b32 = (buf) => [...buf].map((x) => x.toString(2).padStart(8, '0')).join('').match(/.{1,5}/g).map((x) => 'ABCDEFGHIJKLMNOPQRSTUVWXYZ234567'[parseInt(x.padEnd(5, '0'), 2)]).join('')
const tries = {}; const count = (what, who, limit) => { const k = `${what}:${who}:${Math.floor(Date.now() / 9e5)}`; if ((tries[k] = (tries[k] || 0) + 1) > limit) throw fail('Too many tries. Wait 15 minutes and try again.') }
const match = (secret, c, last) => { const now = Math.floor(Date.now() / 3e4); return [now - 1, now, now + 1].find((s) => s > last && totp(secret, s) === c) }
const useCode = (u, typed) => { count('mfa', u.id, 10); const c = String(typed || '').replace(/[\s-]/g, '').toUpperCase(); const s = match(u.mfa, c, u.lastStep); if (s) { u.lastStep = s; return } if (u.spare.includes(c)) { u.spare = u.spare.filter((x) => x !== c); return } throw fail("That code isn't right, or it has been used already") }
const isMe = (u, p) => { count('password', u.id, 10); if (p !== u.password) throw fail("That password isn't right") }
const spares = (u) => { u.spare = Array.from({ length: 8 }, () => b32(randomBytes(7)).slice(0, 10)); return { recoveryCodes: u.spare.map((c) => `${c.slice(0, 5)}-${c.slice(5)}`) } }
const waiting = {}; const resets = {}
// Same rules as the @PreAuthorize checks in the backend
const STAFF = [/^(PUT|DELETE) \/calendar\//, /^GET \/attendance\/all$/, /^GET \/leave\/(all|pending)$/, /^POST \/leave\/(approve|reject)\//, /^(GET|POST|PUT|DELETE) \/payroll(?!\/payslips\/)/, /^(POST|PUT|DELETE) \/reviews\/(?!self-assessment)/, /^GET \/reviews\/cycle\//, /^GET \/users$/, /^GET \/admin\//]
const BOSS = [/^POST \/payroll\/[^/]+\/(approve|reject)$/, /^(PUT|DELETE) \/users\//, /^\w+ \/contact\/messages/]
const ai = (u) => { db.ai[u.id] = (db.ai[u.id] || 0) + 1 }

const R = []
const on = (route, fn) => { const [m, p] = route.split(' '); R.push([m, new RegExp(`^/api${p.replace(/:\w+/g, '([^/]+)')}$`), fn]) }
on('POST /auth/signup', ({ b }) => { if (db.users.some((u) => u.email === b.email)) throw fail('Email already registered'); db.users.push({ ...b, id: id(), role: 'EMPLOYEE', verified: false, active: true, createdAt: stamp() }); code(b.email); return { message: 'Signup successful! Please check your email for OTP verification.' } })
on('POST /auth/resend-otp', ({ b }) => { const u = db.users.find((x) => x.email === b.email); if (!u) throw fail('User not found'); if (u.verified) throw fail('User is already verified'); code(b.email); return { message: 'OTP resent successfully!' } })
on('POST /auth/verify-otp', ({ b }) => { if (db.otp[b.email] !== b.otp) throw fail('Invalid OTP'); const u = db.users.find((x) => x.email === b.email); u.verified = true; delete db.otp[b.email]; return session(u) })
on('POST /auth/login', ({ b }) => { const u = db.users.find((x) => x.email === b.email); if (u && !u.verified) throw fail('Please verify your email first'); if (!u || u.password !== b.password) throw fail('Invalid email or password'); if (u.mfa) { const c = id(); waiting[c] = { u, at: Date.now() }; return { token: null, mfaChallenge: c } } log(u, 'LOGIN', 'USER', u.id, `User logged in: ${u.email}`); return session(u) })
on('POST /auth/mfa', ({ b }) => { const w = waiting[b.challenge]; if (!w || Date.now() - w.at > 3e5) throw fail('This took too long. Sign in again.'); if (w.u.mfa) useCode(w.u, b.code); delete waiting[b.challenge]; log(w.u, 'LOGIN', 'USER', w.u.id, `User logged in: ${w.u.email}`); return session(w.u) })
on('POST /auth/forgot-password', ({ b }) => { count('forgot', b.email, 3); if (db.users.some((x) => x.email === b.email)) { resets[b.email] = { code: '123456', at: Date.now() }; console.log(`  Password reset code for ${b.email}: 123456`) } return { message: 'If that address has an account, a code is on its way.' } })
on('POST /auth/reset-password', ({ b }) => { count('reset', b.email, 5); const r = resets[b.email]; if (!r || r.code !== b.code || Date.now() - r.at > 6e5) throw fail('That code is wrong or has expired'); delete resets[b.email]; const u = db.users.find((x) => x.email === b.email); u.password = b.password; u.before = Math.floor(Date.now() / 1000); log(u, 'UPDATE', 'USER', u.id, `Password reset by email: ${u.email}`); return { message: 'Your password was changed. Sign in with the new one.' } })
on('GET /account/mfa', ({ u }) => ({ enabled: !!u.mfa, recoveryCodesLeft: u.spare?.length || 0 }))
on('POST /account/mfa/setup', ({ u, b }) => { if (u.mfa) throw fail('Two-step sign-in is already on'); isMe(u, b.password); u.pending = randomBytes(20); const secret = b32(u.pending); return { secret, uri: `otpauth://totp/Empowerly:${encodeURIComponent(u.email)}?secret=${secret}&issuer=Empowerly` } })
on('POST /account/mfa/enable', ({ u, b }) => { if (u.mfa || !u.pending) throw fail('Start the setup again'); count('mfa', u.id, 10); const s = match(u.pending, String(b.code).replace(/\s/g, ''), -1); if (!s) throw fail("That code isn't right. Check your phone's clock is set automatically, then use the newest code."); u.mfa = u.pending; delete u.pending; u.lastStep = s; return spares(u) })
on('POST /account/mfa/recovery-codes', ({ u, b }) => { isMe(u, b.password); useCode(u, b.code); return spares(u) })
on('POST /account/mfa/disable', ({ u, b }) => { isMe(u, b.password); useCode(u, b.code); delete u.mfa; u.spare = []; return { message: 'Two-step sign-in is off' } })
on('DELETE /users/:i/mfa', ({ u, a }) => { if (a[0] === u.id) throw fail('Turn off your own two-step sign-in from Your account'); const x = find('users', a[0]); delete x.mfa; x.spare = []; return { message: 'Two-step sign-in was reset' } })
on('GET /attendance/today', ({ u }) => today(u) || null)
on('POST /attendance/checkin', ({ u }) => { if (today(u)) throw fail('Already checked in today. Please check out first.'); const n = new Date(); const a = { id: id(), uid: u.id, date: day(n), checkInTime: stamp(n), checkOutTime: null, totalWorkHours: null, status: 'CHECKED_IN', attendanceStatus: 'PRESENT', isLate: n.getHours() * 60 + n.getMinutes() > 600 }; db.att.unshift(a); log(u, 'CHECK_IN', 'ATTENDANCE', a.id, `User checked in${a.isLate ? ' (LATE)' : ''}`); return a })
on('POST /attendance/checkout', ({ u }) => { const a = today(u); if (!a) throw fail('No check-in found for today. Please check in first.'); if (a.checkOutTime) throw fail('Already checked out for today.'); a.checkOutTime = stamp(); settle(a); log(u, 'CHECK_OUT', 'ATTENDANCE', a.id, 'User checked out'); return a })
on('GET /attendance/history', ({ u }) => db.att.filter((a) => a.uid === u.id))
on('GET /attendance/stats/monthly', ({ u, q }) => { const l = db.att.filter((a) => a.uid === u.id && a.date.startsWith(`${q.get('year')}-${p2(q.get('month'))}`)).sort((a, b) => a.date.localeCompare(b.date)); const c = (s) => l.filter((a) => a.attendanceStatus === s).length; return { attendanceRecords: l, totalDays: l.length, totalPresentDays: c('PRESENT'), totalLateDays: c('LATE'), totalHalfDays: c('HALF_DAY'), totalWorkingHours: l.reduce((n, a) => n + (a.totalWorkHours || 0), 0), totalOvertimeHours: l.reduce((n, a) => n + (a.overtimeMinutes || 0), 0) / 60 } })
on('GET /attendance/all', () => db.att.map((a) => ({ ...a, userName: U(a.uid)?.name || 'N/A', userEmail: U(a.uid)?.email || 'N/A', department: U(a.uid)?.department || 'N/A' })))
on('GET /leave/balance', ({ u }) => balOf(u)); on('GET /leave/my-leaves', ({ u }) => db.leaves.filter((l) => l.employeeId === u.id)); on('GET /leave/all', () => db.leaves.map(leaveOut)); on('GET /leave/pending', () => db.leaves.filter((l) => l.status === 'PENDING').map(leaveOut))
on('POST /leave/apply', ({ u, b }) => { if (b.endDate < b.startDate) throw fail('End date cannot be before start date'); if (db.leaves.some((l) => l.employeeId === u.id && l.status !== 'REJECTED' && !(b.endDate < l.startDate || b.startDate > l.endDate))) throw fail('You already have a leave request for these dates'); const n = Math.round((new Date(b.endDate) - new Date(b.startDate)) / 864e5) + 1; const bal = balOf(u); const k = KEY[b.leaveType]; const l = { id: id(), ...b, employeeId: u.id, numberOfDays: n, status: 'PENDING', isUnpaid: bal[`${k}LeaveTotal`] - bal[`${k}LeaveUsed`] < n, hrRemarks: null, createdAt: stamp() }; db.leaves.unshift(l); log(u, 'LEAVE_APPLY', 'LEAVE', l.id, 'Leave application submitted'); return l })
const decide = (status) => ({ u, a, b }) => { const l = find('leaves', a[0]); if (u.role === 'EMPLOYEE') throw fail('Only HR or Admin can approve leaves'); if (l.status !== 'PENDING') throw fail(`Leave is already ${l.status}`); Object.assign(l, { status, hrRemarks: b.remarks, approvedBy: u.name, approvedAt: stamp() }); if (status === 'APPROVED' && !l.isUnpaid) balOf(U(l.employeeId))[`${KEY[l.leaveType]}LeaveUsed`] += l.numberOfDays; log(u, status === 'APPROVED' ? 'LEAVE_APPROVE' : 'LEAVE_REJECT', 'LEAVE', l.id, `Leave ${status.toLowerCase()} for ${U(l.employeeId).name}`); return l }
on('POST /leave/approve/:i', decide('APPROVED')); on('POST /leave/reject/:i', decide('REJECTED')); on('DELETE /leave/revoke/:i', ({ a }) => { db.leaves = db.leaves.filter((l) => l.id !== a[0]); return { message: 'Leave request cancelled successfully' } })
on('GET /calendar', calOut)
on('PUT /calendar/days-off', ({ u, b }) => { if (WEEK.every((d) => b[d]?.length === 5)) throw fail('Leave at least one working day in the week'); db.daysOff = b; log(u, 'CALENDAR_UPDATE', 'WORK_CALENDAR', 'company', 'Weekly days off changed'); return calOut() })
on('PUT /calendar/holidays/:d', ({ u, a, b }) => { if (!b.name?.trim()) throw fail('Give the holiday a name of up to 80 characters'); db.holidays = [...db.holidays.filter((h) => h.date !== a[0]), { date: a[0], name: b.name.trim() }]; log(u, 'CALENDAR_UPDATE', 'WORK_CALENDAR', 'company', `Holiday saved: ${b.name.trim()}`); return calOut() })
on('DELETE /calendar/holidays/:d', ({ a }) => { db.holidays = db.holidays.filter((h) => h.date !== a[0]); return calOut() })
on('GET /payroll', () => db.runs.map(runOut)); on('POST /payroll', ({ u, b }) => { if (db.runs.some((r) => r.month === b.month && r.year === b.year)) throw blank403(); const r = mkRun(b.month, b.year, u); r.hrNotes = b.hrNotes; return runOut(r) })
on('GET /payroll/payslips/:i/pdf', ({ u, a }) => { if (find('slips', a[0]).employeeId !== u.id) throw blank403(); return Buffer.from('%PDF-1.1\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj 2 0 obj<</Type/Pages/Kids[]/Count 0>>endobj\ntrailer<</Root 1 0 R>>') })
on('GET /payroll/payslips/my', ({ u }) => db.slips.filter((s) => s.employeeId === u.id)); on('GET /payroll/salary-structures', () => db.pay)
on('POST /payroll/salary-structure', ({ b }) => { const s = db.pay.find((x) => x.id === b.id); s ? Object.assign(s, b) : db.pay.push({ id: id(), effectiveTo: null, ...b }); return 'Salary structure saved successfully' })
on('PUT /payroll/entry/:i', ({ a, b }) => { const e = find('entries', a[0]); const { deductions, ...rest } = b; Object.assign(e, rest); calc(e, db.pay.find((s) => s.employeeId === e.employeeId)); const r = find('runs', e.payrollId); r.totalAmount = db.entries.filter((x) => x.payrollId === r.id).reduce((n, x) => n + x.netSalary, 0); return e })
on('GET /payroll/:i/entries', ({ a }) => db.entries.filter((e) => e.payrollId === a[0]))
const move = (from, fn) => ({ u, a, b }) => { const r = find('runs', a[0]); if (r.status !== from) throw blank403(); fn(r, u, b); return runOut(r) }
on('POST /payroll/:i/generate', move('DRAFT', fill)); on('POST /payroll/:i/submit', move('DRAFT', (r) => { r.status = 'PENDING_APPROVAL' }))
on('POST /payroll/:i/approve', move('PENDING_APPROVAL', (r, u, b) => { Object.assign(r, { status: 'APPROVED', approvedBy: u.id, adminNotes: b.adminNotes }); issue(r); log(u, 'PAYROLL_APPROVE', 'PAYROLL', r.id, 'Payroll approved') })); on('POST /payroll/:i/reject', move('PENDING_APPROVAL', (r, u, b) => Object.assign(r, { status: 'REJECTED', approvedBy: u.id, rejectionReason: b.rejectionReason })))
on('DELETE /payroll/:i', ({ a }) => { const r = find('runs', a[0]); db.runs = db.runs.filter((x) => x !== r); db.entries = db.entries.filter((e) => e.payrollId !== r.id) })
on('GET /reviews/cycles', () => db.cycles.map(cycOut)); on('POST /reviews/cycles', ({ u, b }) => cycOut(mkCycle(b, u)))
on('PUT /reviews/cycles/:i/publish', ({ a }) => cycOut(Object.assign(find('cycles', a[0]), { status: 'ACTIVE' }))); on('PUT /reviews/cycles/:i/close', ({ a }) => cycOut(Object.assign(find('cycles', a[0]), { status: 'CLOSED' }))); on('PUT /reviews/cycles/:i/reopen', ({ a, b }) => cycOut(Object.assign(find('cycles', a[0]), { status: 'ACTIVE', endDate: b.newEndDate })))
on('PUT /reviews/cycles/:i/extend', ({ a, q }) => { const c = find('cycles', a[0]); c.endDate = stamp(new Date(+new Date(c.endDate) + (+q.get('minutes') || 30) * 6e4)); return cycOut(c) }); on('DELETE /reviews/cycles/:i', ({ a }) => { db.cycles = db.cycles.filter((c) => c.id !== a[0]); db.reviews = db.reviews.filter((r) => r.cycleId !== a[0]) })
on('GET /reviews/my-review/:i', ({ u, a }) => { const r = db.reviews.find((x) => x.employeeId === u.id && x.cycleId === a[0]); return r ? revOut(r) : undefined })
on('POST /reviews/self-assessment', ({ u, b }) => { const r = db.reviews.find((x) => x.employeeId === u.id && x.cycleId === b.cycleId); if (r?.status !== 'PENDING') throw blank403(); Object.assign(r, { employeeRatings: b.ratings, employeeComment: b.comment, achievements: b.achievements, challenges: b.challenges, goals: b.goals, status: 'SUBMITTED', submittedAt: stamp() }); return revOut(r) })
on('GET /reviews/cycle/:i', ({ a }) => db.reviews.filter((r) => r.cycleId === a[0]).map(revOut)); const mean = (o) => { const v = Object.values(o || {}); return v.length ? v.reduce((x, y) => x + y, 0) / v.length : 0 }
on('PUT /reviews/:i/evaluate', ({ a, b }) => { const r = find('reviews', a[0]); Object.assign(r, b, { status: 'REVIEWED', reviewedAt: stamp(), finalScore: mean(r.employeeRatings) * 0.4 + mean(b.hrRatings) * 0.6 }); return revOut(r) }); on('PUT /reviews/:i/approve', ({ a }) => { const r = find('reviews', a[0]); if (r.status !== 'REVIEWED') throw blank403(); r.status = 'APPROVED'; return revOut(r) }); on('PUT /reviews/:i/reject', ({ a }) => revOut(Object.assign(find('reviews', a[0]), { status: 'REJECTED' })))
const sees = (u) => (m) => !m.deletedForEveryone && !m.deletedForUsers.includes(u.id)
on('GET /chat/conversations', ({ u }) => db.conv.filter((c) => c.ids.includes(u.id) && db.msgs.some((m) => m.conversationId === c.id && sees(u)(m))).map((c) => { const o = U(c.ids.find((x) => x !== u.id)); return { id: c.id, otherUserId: o?.id, otherUserName: o?.name, otherUserEmail: o?.email, otherUserDepartment: o?.department, lastMessage: c.lastMessage, lastMessageTime: c.lastMessageTime, unreadCount: c.unread[u.id] || 0 } }))
on('GET /chat/messages/:i/all', ({ u, a }) => db.msgs.filter((m) => m.conversationId === a[0] && sees(u)(m))); on('POST /chat/send', ({ u, b }) => say(u.id, b.receiverId, b.content)); on('POST /chat/read/:i', ({ u, a }) => { find('conv', a[0]).unread[u.id] = 0; return { message: 'Marked as read' } }); on('GET /chat/unread-count', ({ u }) => ({ count: db.conv.reduce((n, c) => n + (c.unread[u.id] || 0), 0) }))
on('DELETE /chat/messages/:i/delete-for-me', ({ u, a }) => { find('msgs', a[0]).deletedForUsers.push(u.id); return { message: 'ok' } }); on('DELETE /chat/messages/:i/delete-for-everyone', ({ u, a }) => { const m = find('msgs', a[0]); if (m.senderId !== u.id) throw fail('You can only delete your own messages for everyone'); m.deletedForEveryone = true; return { message: 'ok' } }); on('DELETE /chat/clear-all', ({ u }) => { db.msgs.filter((m) => [m.senderId, m.receiverId].includes(u.id)).forEach((m) => m.deletedForUsers.push(u.id)); return { message: 'ok' } })
const mine = (u) => db.meets.filter((m) => m.hostId === u.id || m.people.some((p) => p.userId === u.id))
on('GET /meetings', ({ u }) => mine(u).map(meetOut)); on('GET /meetings/upcoming', ({ u }) => mine(u).filter((m) => m.status === 'SCHEDULED' && new Date(m.scheduledTime) > new Date()).map(meetOut)); on('GET /meetings/link/:i', ({ a }) => { const m = db.meets.find((x) => x.meetingLink === a[0]); if (!m) throw blank403(); return meetOut(m) })
on('POST /meetings', ({ u, b }) => { const { participantIds, ...rest } = b; const m = { id: id(), ...rest, hostId: u.id, status: 'SCHEDULED', meetingLink: randomBytes(6).toString('hex'), createdAt: stamp(), people: participantIds.map((userId) => ({ userId, status: 'INVITED' })) }; db.meets.push(m); return meetOut(m) })
const member = (m, uid) => !!m && (m.hostId === uid || m.people.some((p) => p.userId === uid))
const seat = (status) => ({ u, a, b }) => { const m = find('meets', a[0]); if (!member(m, u.id) && b.meetingLink !== m.meetingLink) throw blank403(); if (status === 'JOINED') m.status = 'IN_PROGRESS'; let p = m.people.find((x) => x.userId === u.id); if (!p) m.people.push((p = { userId: u.id })); p.status = status }
on('POST /meetings/:i/join', seat('JOINED')); on('POST /meetings/:i/leave', seat('LEFT')); on('POST /meetings/:i/invite', ({ u, a, b }) => { const m = find('meets', a[0]); if (m.hostId !== u.id) throw blank403(); b.userIds.forEach((userId) => member(m, userId) || m.people.push({ userId, status: 'INVITED' })) }); on('PUT /meetings/:i/participants/:u', ({ u, a, b }) => { if (a[1] !== u.id || !['ACCEPTED', 'DECLINED'].includes(b.status)) throw blank403(); find('meets', a[0]).people.find((p) => p.userId === a[1]).status = b.status }); on('DELETE /meetings/clear-all', ({ u }) => { db.meets = db.meets.filter((m) => m.hostId !== u.id); return { message: 'ok' } }); on('DELETE /meetings/:i', ({ u, a }) => { const m = find('meets', a[0]); if (m.hostId !== u.id) throw blank403(); m.status = 'ENDED' })
on('GET /motivation', () => [...db.posts].sort((a, b) => b.createdAt.localeCompare(a.createdAt))); on('POST /motivation', ({ u, b }) => { const p = { id: id(), ...b, authorId: u.id, authorName: u.name, authorRole: u.role, likes: [], comments: [], createdAt: stamp(), isHRPost: u.role !== 'EMPLOYEE' }; db.posts.push(p); return p }); on('POST /motivation/generate-quote', ({ u }) => { ai(u); return { quote: 'Good work is a light left on for the next person.' } })
on('POST /motivation/:i/like', ({ u, a }) => { const p = find('posts', a[0]); p.likes = p.likes.includes(u.id) ? p.likes.filter((x) => x !== u.id) : [...p.likes, u.id]; return p }); on('POST /motivation/:i/comment', ({ u, a, b }) => { const p = find('posts', a[0]); p.comments.push({ userId: u.id, userName: u.name, content: b.content, createdAt: stamp() }); return p }); on('DELETE /motivation/:i', ({ a }) => { db.posts = db.posts.filter((p) => p.id !== a[0]); return { message: 'ok' } })
on('GET /skills/my-suggestions', ({ u }) => db.skills.filter((s) => s.userId === u.id)); on('POST /skills/generate', ({ u }) => { ai(u); const s = { id: id(), userId: u.id, status: 'ACTIVE', suggestedSkills: ['API design', 'Database indexing', 'Observability', 'Technical writing', 'Load testing'], completedSkills: [], recommendedCourses: [{ title: 'Sample course: database basics', platform: 'freeCodeCamp', url: 'https://www.freecodecamp.org/', description: 'Sample entry from the mock server.', duration: '4 hours', level: 'Beginner' }], generatedAt: stamp() }; db.skills.unshift(s); return s }); on('PUT /skills/complete', ({ u, b }) => { const s = db.skills.find((x) => x.userId === u.id && x.status === 'ACTIVE'); if (!s) throw fail('', 404); s.completedSkills.push(b.skill); if (s.completedSkills.length >= s.suggestedSkills.length) s.status = 'COMPLETED'; return s })
on('POST /feedback', ({ b }) => mkFeed(b.subject, b.content, b.category)); on('GET /feedback', ({ u }) => (staff(u), db.feedback)); on('GET /feedback/public', () => db.feedback.filter((f) => f.publicReplies.length).map((f) => ({ ...f, privateReply: null, anonymousToken: null }))); on('GET /feedback/statistics', ({ u }) => { staff(u); const c = (s) => db.feedback.filter((f) => f.status === s).length; return { total: db.feedback.length, pending: c('PENDING'), reviewed: c('REVIEWED'), resolved: c('RESOLVED') } }); on('GET /feedback/token/:t', ({ a }) => { const f = db.feedback.find((x) => x.anonymousToken === a[0]); if (!f) throw fail('', 404); return f })
on('POST /feedback/:i/reply/:k', ({ u, a, b }) => { staff(u); const f = find('feedback', a[0]); const r = { repliedBy: u.name, content: b.content, repliedAt: stamp(), isPublic: a[1] === 'public' }; a[1] === 'public' ? f.publicReplies.push(r) : (f.privateReply = r); if (f.status === 'PENDING') f.status = 'REVIEWED'; return f }); on('PUT /feedback/:i/status', ({ a, b }) => Object.assign(find('feedback', a[0]), b)); on('DELETE /feedback/clear', () => ({ message: 'ok', deletedCount: 0 }))
const letter = (type) => ({ u, b }) => { staff(u); const d = { id: id(), ...b, type, generatedBy: u.name, generatedAt: stamp(), fileName: `${type}_${b.employeeName}.pdf` }; db.docs.push(d); return d }
on('POST /documents/offer-letter', letter('OFFER_LETTER')); on('POST /documents/appointment-letter', letter('APPOINTMENT_LETTER')); on('GET /documents/history', ({ u }) => (staff(u), db.docs)); on('GET /documents/:k/:i', () => Buffer.from('%PDF-1.1\n1 0 obj<</Type/Catalog/Pages 2 0 R>>endobj 2 0 obj<</Type/Pages/Kids[3 0 R]/Count 1>>endobj 3 0 obj<</Type/Page/Parent 2 0 R/MediaBox[0 0 300 200]>>endobj\ntrailer<</Root 1 0 R>>')); on('DELETE /documents/clear-all', () => { const n = db.docs.length; db.docs = []; return { deletedCount: n } }); on('DELETE /documents/:k/:i', ({ a }) => { db.docs = db.docs.filter((d) => d.id !== a[1]); return { message: 'ok' } })
const lite = (u) => ({ id: u.id, name: u.name, email: u.email, department: u.department, role: u.role }); on('GET /users', () => db.users.map(open)); on('PUT /users/:i/role', ({ u, a, b }) => { if (a[0] === u.id) throw fail("You can't change your own role"); const x = find('users', a[0]); if (!x.verified) throw fail("This person hasn't confirmed their email yet"); x.role = b.role; log(u, 'UPDATE', 'USER', x.id, `Role changed for ${x.email} to ${b.role}`); return open(x) }); on('GET /users/search', ({ u }) => db.users.filter((x) => x.verified && x.id !== u.id).map(lite)); on('DELETE /users/:i', ({ a }) => { db.users = db.users.filter((u) => u.id !== a[0]); return 'User and all associated data deleted successfully' })
on('GET /admin/stats', () => { const c = (r) => db.users.filter((u) => u.role === r).length; return { totalUsers: db.users.length, totalEmployees: c('EMPLOYEE'), totalHR: c('HR'), totalAdmins: c('ADMIN'), activeToday: db.att.filter((a) => a.date === day(new Date()) && a.status === 'CHECKED_IN').length } })
on('GET /audit-logs', ({ u, q }) => { staff(u); const s = q.get('search') && new RegExp(q.get('search'), 'i'); const l = db.audit.filter((x) => ['action', 'entityType', 'status'].every((k) => !q.get(k) || x[k] === q.get(k)) && (!s || s.test(x.description))); const [p, n] = [+q.get('page') || 0, +q.get('size') || 20]; return { content: l.slice(p * n, p * n + n), totalElements: l.length, totalPages: Math.ceil(l.length / n), number: p } })
on('GET /security/stats', ({ u }) => { staff(u); const n = db.alerts.filter((a) => a.status === 'NEW'); return { totalSessions: 0, totalLogins: 0, unusualLogins: 0, activeAlerts: n.length, criticalAlerts: n.filter((a) => a.severity === 'CRITICAL').length } }); on('GET /security/alerts', () => db.alerts); on('GET /security/login-attempts', () => []); on('GET /security/sessions', () => []); on('PUT /security/alerts/:i/review', ({ a }) => Object.assign(find('alerts', a[0]), { status: 'REVIEWED' })); on('PUT /security/alerts/:i/resolve', ({ a, b }) => Object.assign(find('alerts', a[0]), { status: 'RESOLVED', resolution: b.resolution }))
on('POST /chatbot/ask', ({ u, b }) => { if (u) ai(u); return { response: `This is the mock server, so there is no AI behind this reply. You asked: "${b.message}"` } }); on('GET /token-usage/stats', ({ u }) => ({ requestsUsed: db.ai[u.id] || 0, requestsLimit: 50, tokensUsed: 0, tokensLimit: 10000 }))
on('POST /contact/submit', ({ b }) => { const m = { id: id(), ...b, submittedAt: stamp(), emailSent: false }; db.contact.push(m); return m }); on('GET /contact/messages', () => db.contact); on('DELETE /contact/messages/:i', ({ a }) => { db.contact = db.contact.filter((m) => m.id !== a[0]); return 'Message deleted successfully' })

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://x')
  const origin = req.headers.origin
  if (ORIGINS.includes(origin)) { res.setHeader('Access-Control-Allow-Origin', origin); res.setHeader('Access-Control-Allow-Credentials', 'true') }
  res.setHeader('Access-Control-Allow-Headers', 'authorization,content-type'); res.setHeader('Access-Control-Allow-Methods', 'GET,POST,PUT,DELETE,OPTIONS')
  const send = (status, body) => { res.writeHead(status, { 'Content-Type': Buffer.isBuffer(body) ? 'application/pdf' : typeof body === 'string' ? 'text/plain' : 'application/json' }); res.end(body === undefined ? '' : Buffer.isBuffer(body) || typeof body === 'string' ? body : JSON.stringify(body)) }
  if (req.method === 'OPTIONS') return send(204)
  if (url.pathname === '/ws/info') return send(200, { websocket: true, origins: ['*:*'], cookie_needed: false, entropy: Date.now() % 1e9 })
  try {
    let raw = ''; for await (const c of req) raw += c
    const b = raw ? JSON.parse(raw) : {}
    let u = null
    try { const t = JSON.parse(Buffer.from(req.headers.authorization.split('.')[1], 'base64url')); u = U(t.sub); if (u?.before > t.iat) return send(401) } catch { /* signed out */ }
    for (const [m, re, fn] of R) {
      const hit = m === req.method && url.pathname.match(re)
      if (!hit) continue
      if (!u && !/^\/api\/(auth\/|contact\/submit$)/.test(url.pathname)) throw blank403()
      const call = `${m} ${url.pathname.slice(4)}`
      if (STAFF.some((r) => r.test(call))) staff(u)
      if (BOSS.some((r) => r.test(call))) boss(u)
      return send(200, fn({ u, b, q: url.searchParams, a: hit.slice(1).map(decodeURIComponent) }))
    }
    console.log('  No route:', req.method, url.pathname); send(404)
  } catch (e) { if (!e.status) console.error(e); send(e.status || 500, e.empty || !e.message ? undefined : { error: e.message }) }
})

// Just enough SockJS and STOMP for the meeting room.
const wss = new WebSocketServer({ noServer: true }); const subs = new Set()
server.on('upgrade', (req, s, head) => (/^\/ws\/.+\/websocket$/.test(req.url) ? wss.handleUpgrade(req, s, head, (ws) => {
  const frame = (cmd, h, body = '') => ws.readyState === 1 && ws.send('a' + JSON.stringify([`${cmd}\n${Object.entries(h).map(([k, v]) => `${k}:${v}`).join('\n')}\n\n${body}\0`]))
  const refuse = () => { frame('ERROR', { message: 'Access denied' }); ws.close() }
  let who = null
  ws.send('o')
  ws.on('message', (raw) => { for (const text of JSON.parse(raw)) { const [headPart, ...rest] = text.split('\n\n'); const [cmd, ...hs] = headPart.trim().split('\n'); const h = Object.fromEntries(hs.map((l) => [l.slice(0, l.indexOf(':')), l.slice(l.indexOf(':') + 1)])); const body = rest.join('\n\n').replace(/\0[\s\S]*$/, '')
    const mid = h.destination?.match(/^\/(?:topic|app)\/meeting\/([^/]+)/)?.[1]
    if (cmd === 'CONNECT' || cmd === 'STOMP') { try { who = U(JSON.parse(Buffer.from(h.Authorization.split('.')[1], 'base64url')).sub) } catch { who = null } if (!who) return refuse() }
    if (['SUBSCRIBE', 'SEND'].includes(cmd) && !(who && member(db.meets.find((m) => m.id === mid), who.id))) return refuse()
    if (cmd === 'CONNECT' || cmd === 'STOMP') frame('CONNECTED', { version: '1.2', 'heart-beat': '0,0' })
    else if (cmd === 'SUBSCRIBE') subs.add({ ws, sid: h.id, dest: h.destination, frame })
    else if (cmd === 'SEND') { const [, , , , kind] = h.destination.split('/'); const m = JSON.parse(body); if (kind === 'join') m.type = 'user-joined'; if (kind === 'leave') m.type = 'user-left'; const dest = `/topic/meeting/${mid}`; subs.forEach((x) => x.dest === dest && x.frame('MESSAGE', { destination: dest, subscription: x.sid, 'message-id': id() }, JSON.stringify(m))) } } })
  ws.on('close', () => subs.forEach((x) => x.ws === ws && subs.delete(x)))
}) : s.destroy()))
server.listen(PORT, '127.0.0.1', () => console.log(`Mock backend on http://localhost:${PORT}\n  Sign in as employee@demo.test, hr@demo.test or admin@demo.test. Password for all: Demo@1234\n  New sign-ups: the code is always 123456`))
