import { memo } from 'react'

const COLS = 5
const ROWS = 7
export const WINDOWS = COLS * ROWS
export const YOURS = 17

// A fixed pseudo-random spread, so the same people arrive and leave at the same times on every visit.
const spread = (i, salt) => {
  const x = Math.sin((i + 1) * 12.9898 + salt * 78.233) * 43758.5453
  return x - Math.floor(x)
}
const PEOPLE = Array.from({ length: WINDOWS }, (_, i) => ({
  arrives: 8.35 + spread(i, 1) * 1.7,
  leaves: 17.6 + spread(i, 2) * 4.6,
  scene: ['desk', 'person', 'plant', 'pair', 'lamp', 'person', 'shelf'][Math.floor(spread(i, 3) * 7)],
}))
PEOPLE[8].leaves = 23.98

function Scene({ kind }) {
  switch (kind) {
    case 'person':
      return <g><circle cx="26" cy="24" r="7" /><path d="M11 50c0-11 7-17 15-17s15 6 15 17z" /></g>
    case 'pair':
      return <g><circle cx="17" cy="26" r="6" /><path d="M5 50c0-9 5-15 12-15s11 5 12 15z" /><circle cx="37" cy="23" r="6" /><path d="M26 50c0-11 5-18 11-18s12 7 12 18z" /></g>
    case 'desk':
      return <g><rect x="12" y="22" width="24" height="16" rx="2" /><path d="M22 38h4v5h-4zM5 43h42v4H5z" /></g>
    case 'plant':
      return <g><path d="M20 38h14l-2 12H22zM27 38c-9-3-12-11-11-17 7 2 11 8 11 17zM27 38c0-11 5-16 12-18 0 9-4 15-12 18zM26 36c-2-9 0-17 3-21 3 6 2 14-3 21z" /></g>
    case 'lamp':
      return <g><path d="M26 0h1.5v14H26zM17 24c0-7 4-10 9.500-10S36 17 36 24zM5 45h42v4H5z" /></g>
    default:
      return <g><path d="M8 22h36v3H8zM8 40h36v3H8zM12 10h5v12h-5zM18 12h4v10h-4zM24 9h6v13h-6zM30 30h5v10h-5zM36 28h5v12h-5zM13 31h9v9h-9z" /></g>
  }
}

/**
 * The office. A window is lit while its person is checked in.
 * Pass `hour` for the time of day, or `count` to light that many windows from the ground up.
 */
export default memo(function Building({ hour = 12, count, you = false, className = '' }) {
  const x0 = 78
  const y0 = 150
  return (
    <svg className={`building ${className}`} viewBox="0 0 520 760" role="img" aria-label="An office building whose windows light up as people check in">
      <path className="b-tree far" d="M20 735c-26-34-20-92 14-116 36 22 44 80 18 116z" />
      <path className="b-side" d="M418 118l58 30v587h-58z" />
      <path className="b-face" d="M54 118h364v617H54z" />
      <path className="b-roof" d="M42 104h388v16H42zM430 104l58 30v16l-58-30z" />
      <path className="b-side" d="M96 58h70v46H96zM120 40h22v18h-22z" />
      <path className="b-roof" d="M350 22h4v82h-4zM336 40h32v3h-32zM341 54h22v3h-22z" />
      {[0, 1, 2, 3, 4, 5, 6].map((r) => <path key={r} className="b-slit" d={`M432 ${166 + r * 72}l30 16v34l-30-16z`} />)}
      {PEOPLE.map((p, i) => {
        const row = Math.floor(i / COLS)
        const mine = i === YOURS
        const fromGround = (ROWS - 1 - row) * COLS + (i % COLS)
        const lit = mine && you ? true : count !== undefined ? fromGround < count : !mine && hour >= p.arrives && hour < p.leaves
        return (
          <g key={i} transform={`translate(${x0 + (i % COLS) * 65} ${y0 + row * 72})`} className={`win ${lit ? 'lit' : ''} ${mine && you ? 'yours' : ''}`}>
            <rect width="52" height="50" />
            <Scene kind={mine ? 'person' : p.scene} />
            <path className="b-sill" d="M-3 50h58v5H-3z" />
          </g>
        )
      })}
      <path className="b-base" d="M54 660h364v75H54z" />
      <path className="b-awning" d="M186 656h100l14 20H172z" />
      <path className="b-door" d="M196 676h80v59h-80z" />
      <path className="b-base" d="M234 676h4v59h-4z" />
      <path className="b-slit" d="M78 680h86v34H78zM308 680h86v34h-86z" />
      <path className="b-tree" d="M470 735c-34-30-34-96 2-128 38 28 42 96 8 128z" />
      <path className="b-trunk" d="M471 690h5v45h-5zM30 700h4v35h-4z" />
      <path className="b-street" d="M-2000 735h4520v40H-2000z" />
    </svg>
  )
})
