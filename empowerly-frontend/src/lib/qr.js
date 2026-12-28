// A small QR code maker (byte mode, level L, up to 270 bytes). Made here so that sign-in secrets are never sent to
// an outside QR service. Returns rows of booleans, or null when the text is too long.
const SPEC = [[7, 19], [10, 34], [15, 55], [20, 80], [26, 108], [18, 68, 68], [20, 78, 78], [24, 97, 97], [30, 116, 116], [18, 68, 68, 69, 69]]
const EXP = [], LOG = []
for (let i = 0, x = 1; i < 255; i++) { EXP[i] = EXP[i + 255] = x; LOG[x] = i; x = x & 128 ? (x << 1) ^ 285 : x << 1 }
const times = (a, b) => (a && b ? EXP[LOG[a] + LOG[b]] : 0)

function correction(data, n) {
  let gen = [1]
  for (let i = 0; i < n; i++) gen = [...gen, 0].map((g, j) => g ^ (j ? times(gen[j - 1], EXP[i]) : 0))
  const rest = [...data, ...Array(n).fill(0)]
  data.forEach((_, i) => { const k = rest[i]; if (k) gen.forEach((g, j) => { rest[i + j] ^= times(g, k) }) })
  return rest.slice(data.length)
}
function remainder(value, poly, bits) {
  let v = value << bits
  for (let i = 31 - Math.clz32(v); i >= bits; i--) if ((v >> i) & 1) v ^= poly << (i - bits)
  return (value << bits) | v
}
const MASKS = [(r, c) => (r + c) % 2, (r) => r % 2, (r, c) => c % 3, (r, c) => (r + c) % 3, (r, c) => ((r >> 1) + Math.floor(c / 3)) % 2, (r, c) => ((r * c) % 2) + ((r * c) % 3), (r, c) => (((r * c) % 2) + ((r * c) % 3)) % 2, (r, c) => (((r + c) % 2) + ((r * c) % 3)) % 2]

function ugliness(m) {
  const n = m.length
  let score = 0, dark = 0
  for (const at of [(i, j) => m[i][j], (i, j) => m[j][i]])
    for (let i = 0; i < n; i++) {
      let run = 1, line = ''
      for (let j = 0; j < n; j++) {
        line += at(i, j) ? 1 : 0
        if (j && at(i, j) === at(i, j - 1)) { run++; if (run === 5) score += 3; else if (run > 5) score++ } else run = 1
      }
      score += 40 * (line.match(/(?=10111010000|00001011101)/g) || []).length
    }
  for (let r = 0; r < n; r++) for (let c = 0; c < n; c++) {
    dark += m[r][c] ? 1 : 0
    if (r && c && m[r][c] === m[r - 1][c] && m[r][c] === m[r][c - 1] && m[r][c] === m[r - 1][c - 1]) score += 3
  }
  return score + 10 * Math.floor(Math.abs((dark * 20) / (n * n) - 10))
}

export function qr(text, forced) {
  const bytes = [...new TextEncoder().encode(text)]
  const v = 1 + SPEC.findIndex(([, ...d], i) => d.reduce((a, b) => a + b, 0) >= bytes.length + (i === 9 ? 3 : 2))
  if (!v) return null
  const [ec, ...blocks] = SPEC[v - 1]
  const room = blocks.reduce((a, b) => a + b, 0)

  let bits = '0100' + bytes.length.toString(2).padStart(v > 9 ? 16 : 8, '0') + bytes.map((b) => b.toString(2).padStart(8, '0')).join('')
  bits += '0'.repeat(Math.min(4, room * 8 - bits.length))
  bits = bits.padEnd(Math.ceil(bits.length / 8) * 8, '0')
  const data = bits.match(/.{8}/g).map((b) => parseInt(b, 2))
  for (let i = 0; data.length < room; i++) data.push(i % 2 ? 17 : 236)
  let from = 0
  const parts = blocks.map((n) => data.slice(from, (from += n)))
  const extra = parts.map((p) => correction(p, ec))
  const words = []
  for (let i = 0; i < Math.max(...blocks); i++) parts.forEach((p) => i < p.length && words.push(p[i]))
  for (let i = 0; i < ec; i++) extra.forEach((p) => words.push(p[i]))

  const n = 17 + 4 * v
  const grid = Array.from({ length: n }, () => Array(n).fill(null))
  const eye = (R, C) => { for (let r = -1; r < 8; r++) for (let c = -1; c < 8; c++) if (grid[R + r]?.[C + c] !== undefined) { const d = Math.max(Math.abs(r - 3), Math.abs(c - 3)); grid[R + r][C + c] = d !== 2 && d !== 4 } }
  eye(0, 0); eye(0, n - 7); eye(n - 7, 0)
  const gap = v > 6 ? (n - 13) / 2 : n - 13
  const spots = v === 1 ? [] : v > 6 ? [6, 6 + gap, n - 7] : [6, n - 7]
  for (const R of spots) for (const C of spots) if (grid[R][C] === null) for (let r = -2; r < 3; r++) for (let c = -2; c < 3; c++) grid[R + r][C + c] = Math.max(Math.abs(r), Math.abs(c)) !== 1
  for (let i = 8; i < n - 8; i++) { grid[6][i] ??= i % 2 === 0; grid[i][6] ??= i % 2 === 0 }

  const stamp = (g, mask) => {
    const f = remainder(8 | mask, 0x537, 10) ^ 0x5412 // 01 = level L
    for (let i = 0; i < 15; i++) {
      const on = !!((f >> i) & 1)
      if (i < 6) g[i][8] = on; else if (i < 8) g[i + 1][8] = on; else g[n - 15 + i][8] = on
      if (i < 8) g[8][n - 1 - i] = on; else if (i < 9) g[8][7] = on; else g[8][14 - i] = on
    }
    g[n - 8][8] = true
    if (v > 6) { const t = remainder(v, 0x1f25, 12); for (let i = 0; i < 18; i++) g[Math.floor(i / 3)][(i % 3) + n - 11] = g[(i % 3) + n - 11][Math.floor(i / 3)] = !!((t >> i) & 1) }
  }
  stamp(grid, 0)
  const free = []
  for (let right = n - 1, up = true; right > 0; right -= 2, up = !up) {
    if (right === 6) right--
    for (let i = 0; i < n; i++) for (const c of [right, right - 1]) { const r = up ? n - 1 - i : i; if (grid[r][c] === null) free.push([r, c]) }
  }
  const draw = (mask) => {
    const g = grid.map((r) => [...r])
    free.forEach(([r, c], i) => { g[r][c] = !!(((words[i >> 3] >> (7 - (i % 8))) & 1) ^ (MASKS[mask](r, c) ? 0 : 1)) })
    stamp(g, mask)
    return g
  }
  if (forced !== undefined) return draw(forced)
  return MASKS.map((_, i) => draw(i)).map((g) => [ugliness(g), g]).sort((a, b) => a[0] - b[0])[0][1]
}
