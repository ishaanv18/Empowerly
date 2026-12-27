import { useEffect, useState } from 'react'
import { motion } from 'motion/react'
import { hourOf, parse, time } from '../lib/format'

export function useNow(ms = 30000) {
  const [now, set] = useState(() => new Date())
  useEffect(() => { const t = setInterval(() => set(new Date()), ms); return () => clearInterval(t) }, [ms])
  return now
}

/** Today from 00 to 24, with the hours you have been checked in filled. */
export default function DayLine({ record }) {
  const now = useNow()
  const at = hourOf(now)
  const pc = (h) => `${(h / 24) * 100}%`
  const start = record?.checkInTime && hourOf(parse(record.checkInTime))
  const stop = record?.checkOutTime ? hourOf(parse(record.checkOutTime)) : at
  return (
    <div className="dayline" role="img" aria-label={record?.checkInTime ? `Checked in at ${time(record.checkInTime)}${record.checkOutTime ? `, out at ${time(record.checkOutTime)}` : ''}` : 'Not checked in yet'}>
      <div className="track">
        <i className="late" style={{ left: pc(10) }}><span>Late after 10:00</span></i>
        {start !== undefined && start !== null && !!record && (
          <motion.b style={{ left: pc(start) }} initial={{ width: 0 }} animate={{ width: pc(Math.max(0.12, stop - start)) }} transition={{ duration: 1, ease: [0.2, 0.8, 0.2, 1] }} />
        )}
        <u style={{ left: pc(at) }} />
      </div>
      <div className="hours">{[0, 6, 12, 18, 24].map((h) => <span key={h}>{String(h).padStart(2, '0')}</span>)}</div>
    </div>
  )
}
