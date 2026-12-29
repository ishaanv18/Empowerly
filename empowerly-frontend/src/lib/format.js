const loc = 'en-IN'
export const parse = (v) => {
  if (!v) return null
  // Date-only strings parse as UTC by default; the backend means the local day.
  const d = /^\d{4}-\d{2}-\d{2}$/.test(v) ? new Date(`${v}T00:00:00`) : new Date(v)
  return isNaN(d) ? null : d
}
const fmt = (opts) => {
  const f = new Intl.DateTimeFormat(loc, opts)
  return (v) => {
    const d = v instanceof Date ? v : parse(v)
    return d ? f.format(d) : '–'
  }
}
export const date = fmt({ day: 'numeric', month: 'short', year: 'numeric' })
export const dayMonth = fmt({ day: 'numeric', month: 'short' })
export const weekday = fmt({ weekday: 'long', day: 'numeric', month: 'long' })
export const time = fmt({ hour: '2-digit', minute: '2-digit', hourCycle: 'h23' })
export const dateTime = (v) => (parse(v) ? `${dayMonth(v)}, ${time(v)}` : '–')
export const monthName = (m, y) => fmt({ month: 'long', ...(y && { year: 'numeric' }) })(new Date(y || 2026, m - 1, 1))

export const money = (n) =>
  new Intl.NumberFormat(loc, { style: 'currency', currency: 'INR', maximumFractionDigits: 0 }).format(n || 0)
export const hours = (h) => {
  if (h === null || h === undefined) return '–'
  const m = Math.round(h * 60)
  return `${Math.floor(m / 60)}h ${String(m % 60).padStart(2, '0')}m`
}
export const plural = (n, one, many = `${one}s`) => `${n} ${n === 1 ? one : many}`

const WORDS = { HR: 'HR', DEVOPS: 'DevOps', PF: 'PF', HRA: 'HRA', DA: 'DA', OTP: 'OTP', USER: 'User' }
export const words = (s) => {
  if (!s) return '–'
  if (WORDS[s]) return WORDS[s]
  const t = String(s).replace(/([a-z])([A-Z])/g, '$1 $2').replace(/_/g, ' ').toLowerCase()
  return (t[0].toUpperCase() + t.slice(1)).replace(/\botp\b/i, 'OTP')
}

const p2 = (n) => String(n).padStart(2, '0')
export const isoDay = (d = new Date()) => `${d.getFullYear()}-${p2(d.getMonth() + 1)}-${p2(d.getDate())}`
export const isoLocal = (d) => `${isoDay(d)}T${p2(d.getHours())}:${p2(d.getMinutes())}`
const WEEK = ['SUNDAY', 'MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY']
/** Days from a to b that aren't weekly days off or holidays. The server counts the same way. */
export function workingDays(cal, a, b) {
  if (!a || !b) return 0
  let n = 0
  const end = parse(b)
  for (let d = new Date(parse(a)), i = 0; d <= end && i < 367; d.setDate(d.getDate() + 1), i++) {
    const off = cal.daysOff[WEEK[d.getDay()]]?.includes(Math.ceil(d.getDate() / 7))
    if (!off && !cal.holidays.some((h) => h.date === isoDay(d))) n++
  }
  return n
}
export const hourOf = (d) => d.getHours() + d.getMinutes() / 60
export const clock = (h) => {
  const m = Math.round(h * 60)
  return `${p2(Math.floor(m / 60))}:${p2(m % 60)}`
}

export function downloadCsv(name, rows) {
  // A leading =, +, - or @ would run as a formula in Excel.
  const cell = (v) => {
    let s = String(v ?? '')
    if (typeof v !== 'number' && /^[=+\-@\t\r]/.test(s)) s = `'${s}`
    return `"${s.replace(/"/g, '""')}"`
  }
  saveBlob(name, new Blob(['\ufeff' + rows.map((r) => r.map(cell).join(',')).join('\r\n')], { type: 'text/csv' }))
}
export function saveBlob(name, blob) {
  const a = document.createElement('a')
  a.href = URL.createObjectURL(blob)
  a.download = name
  a.click()
  setTimeout(() => URL.revokeObjectURL(a.href), 1000)
}
