import { deviceId, readSession } from './session'

export const API_URL = (import.meta.env.VITE_API_URL || 'http://localhost:8080/api').replace(/\/$/, '')
export const WS_URL = API_URL.replace(/\/api$/, '') + '/ws'

export class ApiError extends Error {
  constructor(message, status) {
    super(message)
    this.status = status
  }
}

// The backend answers unhandled business errors with an empty 403 (Spring Security covers /error),
// so 403 cannot be read as "signed out". Only a 401, or a token past its expiry, ends the session.
const FALLBACK = {
  400: 'Some of the details were not accepted. Check them and try again.',
  401: 'Your session has ended. Sign in again.',
  403: 'The server turned this down. Your role may not allow it, or the record has already moved on. Refresh and try again.',
  404: 'That record no longer exists.',
  500: 'The server ran into a problem. Try again in a moment.',
}

// The host puts an idle server to sleep, and waking it takes a minute or two. Say so when a first request drags.
const IDLE = 10 * 60 * 1000
let lastAnswer = 0
let waiting = 0
const tellWaking = (on) => window.dispatchEvent(new CustomEvent('empowerly:waking', { detail: on }))

async function reach(url, options) {
  const timer = setTimeout(() => Date.now() - lastAnswer > IDLE && tellWaking(true), 5000)
  waiting++
  try {
    const res = await fetch(url, options)
    lastAnswer = Date.now()
    return res
  } finally {
    clearTimeout(timer)
    waiting--
    if (!waiting || Date.now() - lastAnswer < IDLE) tellWaking(false)
  }
}

async function request(method, path, options) {
  if (method === 'GET') return send(method, path, options)
  // Any change can affect any list, so answers from before it, or on their way during it, are not shown again.
  forget()
  try {
    return await send(method, path, options)
  } finally {
    forget()
  }
}

async function send(method, path, { body, params, blob } = {}) {
  const session = readSession()
  const isPublic = path.startsWith('/auth/') || path === '/contact/submit'
  const query = new URLSearchParams(
    Object.entries(params || {}).filter(([, v]) => v !== undefined && v !== null && v !== ''),
  ).toString()

  let res
  try {
    res = await reach(`${API_URL}${path}${query ? `?${query}` : ''}`, {
      method,
      headers: {
        ...(body !== undefined && { 'Content-Type': 'application/json' }),
        ...(path.startsWith('/auth/') && { 'X-Device': deviceId() }),
        ...(session && !isPublic && { Authorization: `Bearer ${session.token}` }),
      },
      body: body !== undefined ? JSON.stringify(body) : undefined,
    })
  } catch {
    throw new ApiError(`Can't reach the Empowerly server at ${API_URL}. Check that it is running.`, 0)
  }

  if (blob && res.ok) return res.blob()
  const text = await res.text()
  let data = null
  if (text) {
    try {
      data = JSON.parse(text)
    } catch {
      data = text
    }
  }
  if (!res.ok) {
    if (!isPublic && (res.status === 401 || (res.status === 403 && !session))) {
      window.dispatchEvent(new Event('empowerly:signed-out'))
    }
    const said = typeof data === 'string' ? data : data?.error && data?.status ? data.message : data?.error || data?.message
    throw new ApiError(said || FALLBACK[res.status] || FALLBACK[500], res.status)
  }
  return data
}

// The last answers, so a page someone returns to shows at once while useApi fetches it again.
// Only in memory, for a few minutes, and never past a sign-out.
const KEEP = 5 * 60 * 1000
const TOGETHER = 50
const seen = new Map()
const asked = new Map()
let owner
let round = 0
export function forget() {
  seen.clear()
  asked.clear()
  round++
}

/** Parts of a page that ask for the same thing at the same moment share one request. */
function get(path, params) {
  const token = readSession()?.token
  if (token !== owner) forget()
  owner = token
  const key = path + JSON.stringify(params || {})
  const now = Date.now()
  const same = asked.get(key)
  if (same && now - same.at < TOGETHER) return same.answer
  const mine = round
  const answer = request('GET', path, { params }).then((data) => {
    if (mine === round) seen.set(key, { data, at: Date.now() })
    return data
  })
  const old = seen.get(key)
  if (old && now - old.at < KEEP) answer.seen = old.data
  asked.set(key, { answer, at: now })
  return answer
}
const post = (p, body) => request('POST', p, { body })
const put = (p, body, params) => request('PUT', p, { body, params })
const del = (p, params) => request('DELETE', p, { params })

export const api = {
  auth: {
    signup: (b) => post('/auth/signup', b),
    verify: (email, otp) => post('/auth/verify-otp', { email, otp }),
    login: (email, password) => post('/auth/login', { email, password }),
    mfa: (challenge, code) => post('/auth/mfa', { challenge, code }),
    forgot: (email) => post('/auth/forgot-password', { email }),
    reset: (email, code, password) => post('/auth/reset-password', { email, code, password }),
    resend: (email) => post('/auth/resend-otp', { email }),
  },
  account: {
    mfa: () => get('/account/mfa'),
    setup: (password) => post('/account/mfa/setup', { password }),
    enable: (code) => post('/account/mfa/enable', { code }),
    recoveryCodes: (password, code) => post('/account/mfa/recovery-codes', { password, code }),
    disable: (password, code) => post('/account/mfa/disable', { password, code }),
  },
  attendance: {
    today: () => get('/attendance/today'),
    checkIn: () => post('/attendance/checkin'),
    checkOut: () => post('/attendance/checkout'),
    history: () => get('/attendance/history'),
    month: (year, month) => get('/attendance/stats/monthly', { year, month }),
    all: () => get('/attendance/all'),
    askFix: (b) => post('/attendance/corrections', b),
    myFixes: () => get('/attendance/corrections/mine'),
    withdrawFix: (id) => del(`/attendance/corrections/${id}`),
    fixes: () => get('/attendance/corrections'),
    answerFix: (id, yes, remarks) => post(`/attendance/corrections/${id}/${yes ? 'approve' : 'reject'}`, { remarks }),
  },
  leave: {
    apply: (b) => post('/leave/apply', b),
    mine: () => get('/leave/my-leaves'),
    balance: (year) => get(year ? `/leave/balance/${year}` : '/leave/balance'),
    revoke: (id) => del(`/leave/revoke/${id}`),
    days: () => get('/leave/days'),
    setDays: (year, b) => put(`/leave/days/${year}`, b),
    miscounted: () => get('/leave/miscounted'),
    recount: (id) => post(`/leave/miscounted/${id}`),
    pending: () => get('/leave/pending'),
    all: () => get('/leave/all'),
    approve: (id, remarks) => post(`/leave/approve/${id}`, { remarks }),
    reject: (id, remarks) => post(`/leave/reject/${id}`, { remarks }),
  },
  announcements: {
    all: () => get('/announcements'),
    post: (b) => post('/announcements', b),
    remove: (id) => del(`/announcements/${id}`),
  },
  bell: { view: () => get('/notifications'), read: (upTo) => post('/notifications/read', { upTo }) },
  team: {
    view: () => get('/team'),
    office: () => get('/team/office'),
    calendar: (year, month) => get('/team/calendar', { year, month }),
    leave: {
      all: () => get('/team/leaves'),
      approve: (id, remarks) => post(`/team/leaves/${id}/approve`, { remarks }),
      reject: (id, remarks) => post(`/team/leaves/${id}/reject`, { remarks }),
    },
    fixes: () => get('/team/corrections'),
    answerFix: (id, yes, remarks) => post(`/team/corrections/${id}/${yes ? 'approve' : 'reject'}`, { remarks }),
  },
  calendar: {
    view: () => get('/calendar'),
    daysOff: (b) => put('/calendar/days-off', b),
    addHoliday: (date, name) => put(`/calendar/holidays/${date}`, { name }),
    removeHoliday: (date) => del(`/calendar/holidays/${date}`),
  },
  payroll: {
    all: () => get('/payroll'),
    entries: (id) => get(`/payroll/${id}/entries`),
    create: (b) => post('/payroll', b),
    generate: (id) => post(`/payroll/${id}/generate`),
    updateEntry: (id, b) => put(`/payroll/entry/${id}`, b),
    submit: (id) => post(`/payroll/${id}/submit`),
    approve: (id, adminNotes) => post(`/payroll/${id}/approve`, { adminNotes }),
    reject: (id, rejectionReason) => post(`/payroll/${id}/reject`, { rejectionReason }),
    remove: (id) => del(`/payroll/${id}`),
    payslips: () => get('/payroll/payslips/my'),
    payslipPdf: (id) => request('GET', `/payroll/payslips/${id}/pdf`, { blob: true }),
    structures: () => get('/payroll/salary-structures'),
    saveStructure: (b) => post('/payroll/salary-structure', b),
  },
  reports: {
    month: (year, month) => get(`/reports/${year}/${month}`),
    file: (year, month, kind) => request('GET', `/reports/${year}/${month}/${kind}`, { blob: true }),
  },
  reviews: {
    cycles: () => get('/reviews/cycles'),
    createCycle: (b) => post('/reviews/cycles', b),
    publish: (id) => put(`/reviews/cycles/${id}/publish`),
    close: (id) => put(`/reviews/cycles/${id}/close`),
    reopen: (id, newEndDate) => put(`/reviews/cycles/${id}/reopen`, { newEndDate }),
    extend: (id, minutes) => put(`/reviews/cycles/${id}/extend`, undefined, { minutes }),
    removeCycle: (id) => del(`/reviews/cycles/${id}`),
    mine: (cycleId) => get(`/reviews/my-review/${cycleId}`),
    submit: (b) => post('/reviews/self-assessment', b),
    byCycle: (cycleId) => get(`/reviews/cycle/${cycleId}`),
    evaluate: (id, b) => put(`/reviews/${id}/evaluate`, b),
    approve: (id) => put(`/reviews/${id}/approve`),
    reject: (id) => put(`/reviews/${id}/reject`),
  },
  chat: {
    conversations: () => get('/chat/conversations'),
    messages: (id) => get(`/chat/messages/${id}/all`),
    send: (receiverId, content) => post('/chat/send', { receiverId, content }),
    read: (id) => post(`/chat/read/${id}`),
    unread: () => get('/chat/unread-count'),
    deleteForMe: (id) => del(`/chat/messages/${id}/delete-for-me`),
    deleteForAll: (id) => del(`/chat/messages/${id}/delete-for-everyone`),
    clear: () => del('/chat/clear-all'),
  },
  meetings: {
    mine: () => get('/meetings'),
    upcoming: () => get('/meetings/upcoming'),
    byLink: (link) => get(`/meetings/link/${link}`),
    create: (b) => post('/meetings', b),
    invite: (id, userIds) => post(`/meetings/${id}/invite`, { userIds }),
    join: (id, meetingLink) => post(`/meetings/${id}/join`, { meetingLink }),
    leave: (id) => post(`/meetings/${id}/leave`),
    end: (id) => del(`/meetings/${id}`),
    answer: (id, userId, status) => put(`/meetings/${id}/participants/${userId}`, { status }),
    clear: () => del('/meetings/clear-all'),
  },
  wall: {
    all: () => get('/motivation'),
    create: (b) => post('/motivation', b),
    like: (id) => post(`/motivation/${id}/like`),
    comment: (id, content) => post(`/motivation/${id}/comment`, { content }),
    remove: (id) => del(`/motivation/${id}`),
    quote: (category) => post('/motivation/generate-quote', { category }),
  },
  skills: {
    generate: () => post('/skills/generate'),
    mine: () => get('/skills/my-suggestions'),
    complete: (skill) => put('/skills/complete', { skill }),
  },
  feedback: {
    submit: (b) => post('/feedback', b),
    byToken: (t) => get(`/feedback/token/${encodeURIComponent(t)}`),
    published: () => get('/feedback/public'),
    all: () => get('/feedback'),
    stats: () => get('/feedback/statistics'),
    replyPublic: (id, content) => post(`/feedback/${id}/reply/public`, { content }),
    replyPrivate: (id, content) => post(`/feedback/${id}/reply/private`, { content }),
    status: (id, status) => put(`/feedback/${id}/status`, { status }),
    clear: (status) => del('/feedback/clear', { status }),
  },
  documents: {
    history: () => get('/documents/history'),
    offer: (b) => post('/documents/offer-letter', b),
    appointment: (b) => post('/documents/appointment-letter', b),
    file: (type, id) =>
      request('GET', `/documents/${type === 'OFFER_LETTER' ? 'offer-letter' : 'appointment-letter'}/${id}`, { blob: true }),
    remove: (type, id) => del(`/documents/${type}/${id}`),
    clear: () => del('/documents/clear-all'),
  },
  users: {
    all: () => get('/users'),
    colleagues: (query) => get('/users/search', { query }),
    setRole: (id, role) => put(`/users/${id}/role`, { role }),
    setManager: (id, managerId) => put(`/users/${id}/manager`, { managerId }),
    resetMfa: (id) => del(`/users/${id}/mfa`),
    remove: (id) => del(`/users/${id}`),
  },
  admin: { stats: () => get('/admin/stats') },
  audit: {
    list: (params) => get('/audit-logs', params),
    stats: () => get('/audit-logs/stats'),
  },
  security: {
    stats: () => get('/security/stats'),
    alerts: () => get('/security/alerts'),
    review: (id) => put(`/security/alerts/${id}/review`),
    resolve: (id, resolution) => put(`/security/alerts/${id}/resolve`, { resolution }),
    logins: () => get('/security/login-attempts'),
    sessions: () => get('/security/sessions'),
    signedOut: () => post('/security/sign-out'),
  },
  assistant: {
    ask: (message) => post('/chatbot/ask', { message }),
    usage: () => get('/token-usage/stats'),
  },
  contact: {
    submit: (b) => post('/contact/submit', b),
    all: () => get('/contact/messages'),
    remove: (id) => del(`/contact/messages/${id}`),
  },
}
