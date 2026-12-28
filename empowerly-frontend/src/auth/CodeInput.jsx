import { motion } from 'motion/react'

/** Six boxes that light up as the code is typed. `onFull` runs once all six are in. */
export default function CodeInput({ ref, value, onChange, onFull, shake, label = 'Six-digit code', ...rest }) {
  const type = (e) => {
    const v = e.target.value.replace(/\D/g, '').slice(0, 6)
    onChange(v)
    if (v.length === 6) onFull?.(v)
  }
  return (
    <motion.label className="otp" animate={shake ? { x: [0, -10, 10, -6, 6, 0] } : { x: 0 }} transition={{ duration: 0.4 }}>
      <span className="sr">{label}</span>
      <input ref={ref} inputMode="numeric" autoComplete="one-time-code" value={value} onChange={type} {...rest} />
      {Array.from({ length: 6 }, (_, i) => <i key={i} aria-hidden="true" className={i === value.length ? 'next' : value[i] ? 'on' : ''}>{value[i]}</i>)}
    </motion.label>
  )
}
