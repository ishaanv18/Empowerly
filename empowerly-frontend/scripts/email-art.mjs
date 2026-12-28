// Draws the animated pictures used in Empowerly's emails: public/email/building.gif and door.gif.
// Mail apps such as Gmail strip CSS animation, so movement has to be a GIF. Run: node scripts/email-art.mjs
import { writeFileSync } from 'node:fs'

const SCALE = 2 // sharp on phone screens
const SUB = 4 // samples per pixel edge, for smooth outlines
const WIDTH = 560
const C = {
  sky: '#3f3697', moon: '#ece8ff', star: '#a9a3e6', face: '#262a68', side: '#181b48', roof: '#10123a', slit: '#30357c',
  off: '#34398a', sun: '#ffd23f', navy: '#14163a', coral: '#ff6b4a', door: '#ffd98a', glow: '#fff6d0', tree: '#1f6b52', far: '#2b8263',
}
const rgb = (h) => [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16))
const mix = (a, b, t) => rgb(a).map((v, i) => Math.round(v + (rgb(b)[i] - v) * t))

// ---- a small path filler ----
function outline(d) {
  const shapes = []
  let pts, x = 0, y = 0, cx = 0, cy = 0
  for (const [, cmd, rest] of d.matchAll(/([a-z])([^a-z]*)/gi)) {
    const n = (rest.match(/-?\d*\.?\d+/g) || []).map(Number)
    const rel = cmd === cmd.toLowerCase()
    const c = cmd.toLowerCase()
    if (c === 'z') { [x, y] = pts[0]; continue }
    const size = { m: 2, l: 2, h: 1, v: 1, c: 6, s: 4 }[c]
    for (let i = 0; i < n.length; i += size) {
      const a = n.slice(i, i + size)
      const X = (v) => (rel ? x + v : v), Y = (v) => (rel ? y + v : v)
      if (c === 'm' && i === 0) { x = X(a[0]); y = Y(a[1]); pts = [[x, y]]; shapes.push(pts) }
      else if (c === 'm' || c === 'l') { const nx = X(a[0]); y = Y(a[1]); x = nx; pts.push([x, y]) }
      else if (c === 'h') { x = X(a[0]); pts.push([x, y]) }
      else if (c === 'v') { y = Y(a[0]); pts.push([x, y]) }
      else {
        const p = c === 's' ? [2 * x - cx, 2 * y - cy, X(a[0]), Y(a[1]), X(a[2]), Y(a[3])] : [X(a[0]), Y(a[1]), X(a[2]), Y(a[3]), X(a[4]), Y(a[5])]
        const [x0, y0] = [x, y]
        for (let k = 1; k <= 14; k++) {
          const t = k / 14, u = 1 - t
          pts.push([u ** 3 * x0 + 3 * u * u * t * p[0] + 3 * u * t * t * p[2] + t ** 3 * p[4], u ** 3 * y0 + 3 * u * u * t * p[1] + 3 * u * t * t * p[3] + t ** 3 * p[5]])
        }
        ;[cx, cy, x, y] = p.slice(2)
        continue
      }
      cx = x; cy = y
    }
  }
  return shapes
}
const paths = new Map()
const path = (d) => paths.get(d) || paths.set(d, outline(d)).get(d)
const circle = (x, y, r) => [Array.from({ length: 48 }, (_, i) => [x + r * Math.cos(i * Math.PI / 24), y + r * Math.sin(i * Math.PI / 24)])]

class Picture {
  constructor(h, from) { this.w = WIDTH * SCALE; this.h = h * SCALE; this.px = from ? from.px.slice() : new Uint8Array(this.w * this.h * 3) }
  copy() { return new Picture(this.h / SCALE, this) }
  fill(shapes, colour, dx = 0, dy = 0, k = 1) {
    if (typeof shapes === 'string') shapes = path(shapes)
    const c = typeof colour === 'string' ? rgb(colour) : colour
    const f = SCALE * SUB
    for (const shape of shapes) {
      const p = shape.map(([x, y]) => [(x * k + dx) * f, (y * k + dy) * f])
      const ys = p.map((q) => q[1]), xs = p.map((q) => q[0])
      const top = Math.max(0, Math.floor(Math.min(...ys) / SUB)), end = Math.min(this.h, Math.ceil(Math.max(...ys) / SUB))
      const left = Math.max(0, Math.floor(Math.min(...xs) / SUB)), right = Math.min(this.w, Math.ceil(Math.max(...xs) / SUB))
      if (right <= left) continue
      const cover = new Uint8Array(right - left)
      for (let y = top; y < end; y++) {
        cover.fill(0)
        for (let s = 0; s < SUB; s++) {
          const sy = y * SUB + s + 0.5, hit = []
          p.forEach(([x1, y1], i) => { const [x2, y2] = p[(i + 1) % p.length]; if (y1 <= sy !== y2 <= sy) hit.push([x1 + ((sy - y1) / (y2 - y1)) * (x2 - x1), y1 < y2 ? 1 : -1]) })
          hit.sort((a, b) => a[0] - b[0])
          for (let i = 0, turns = 0; i < hit.length - 1; i++) {
            turns += hit[i][1]
            if (!turns) continue
            for (let sx = Math.max(left * SUB, Math.ceil(hit[i][0] - 0.5)); sx < Math.min(right * SUB, hit[i + 1][0] - 0.5); sx++) cover[(sx / SUB | 0) - left]++
          }
        }
        for (let x = left; x < right; x++) {
          const t = cover[x - left] / (SUB * SUB)
          if (!t) continue
          const o = (y * this.w + x) * 3
          for (let i = 0; i < 3; i++) this.px[o + i] = Math.round(this.px[o + i] + (c[i] - this.px[o + i]) * t)
        }
      }
    }
    return this
  }
  box(x, y, w, h, c) { return this.fill([[[x, y], [x + w, y], [x + w, y + h], [x, y + h]]], c) }
}

// ---- GIF writer: one palette, and each frame stores only the area that changed ----
function lzw(data) {
  const out = []
  let bits = 0, held = 0, size = 9, next = 258, dict = new Map()
  const put = (code) => { held |= code << bits; bits += size; while (bits >= 8) { out.push(held & 255); held >>>= 8; bits -= 8 } }
  put(256)
  let cur = data[0]
  for (let i = 1; i < data.length; i++) {
    const key = cur * 256 + data[i], hit = dict.get(key)
    if (hit !== undefined) { cur = hit; continue }
    put(cur)
    if (next < 4096) { if (next === 1 << size && size < 12) size++; dict.set(key, next++) }
    else { put(256); dict = new Map(); next = 258; size = 9 }
    cur = data[i]
  }
  put(cur); put(257); if (bits) out.push(held & 255)
  return out
}
function gif(file, frames) {
  const { w, h } = frames[0].pic
  const seen = new Map()
  for (const { pic } of frames) for (let i = 0; i < pic.px.length; i += 3) { const k = pic.px[i] << 16 | pic.px[i + 1] << 8 | pic.px[i + 2]; seen.set(k, (seen.get(k) || 0) + 1) }
  const pal = [...seen].sort((a, b) => b[1] - a[1]).slice(0, 256).map(([k]) => k)
  const index = new Map(pal.map((k, i) => [k, i]))
  const find = (k) => {
    if (index.has(k)) return index.get(k)
    let best = 0, gap = Infinity
    pal.forEach((p, i) => { const d = ((p >> 16) - (k >> 16)) ** 2 + ((p >> 8 & 255) - (k >> 8 & 255)) ** 2 + ((p & 255) - (k & 255)) ** 2; if (d < gap) { gap = d; best = i } })
    index.set(k, best); return best
  }
  const u16 = (n) => [n & 255, n >> 8]
  const bytes = [...Buffer.from('GIF89a'), ...u16(w), ...u16(h), 0xf7, 0, 0]
  for (let i = 0; i < 256; i++) bytes.push((pal[i] || 0) >> 16, (pal[i] || 0) >> 8 & 255, (pal[i] || 0) & 255)
  bytes.push(0x21, 0xff, 11, ...Buffer.from('NETSCAPE2.0'), 3, 1, 0, 0, 0)
  let before = null
  const kept = []
  for (const { pic, ms } of frames) {
    const now = new Uint8Array(w * h)
    for (let i = 0; i < now.length; i++) now[i] = find(pic.px[i * 3] << 16 | pic.px[i * 3 + 1] << 8 | pic.px[i * 3 + 2])
    let x0 = 0, y0 = 0, x1 = w - 1, y1 = h - 1
    if (before) {
      x0 = w; y0 = h; x1 = -1; y1 = -1
      for (let y = 0; y < h; y++) for (let x = 0; x < w; x++) if (now[y * w + x] !== before[y * w + x]) { x0 = Math.min(x0, x); x1 = Math.max(x1, x); y0 = Math.min(y0, y); y1 = y }
      if (x1 < 0) { kept.at(-1).ms += ms; continue }
    }
    const part = []
    for (let y = y0; y <= y1; y++) for (let x = x0; x <= x1; x++) part.push(now[y * w + x])
    kept.push({ ms, area: [x0, y0, x1 - x0 + 1, y1 - y0 + 1], part }); before = now
  }
  for (const { ms, area, part } of kept) {
    bytes.push(0x21, 0xf9, 4, 4, ...u16(Math.round(ms / 10)), 0, 0, 0x2c, ...area.flatMap(u16), 0, 8)
    const data = lzw(part)
    for (let i = 0; i < data.length; i += 255) { const b = data.slice(i, i + 255); bytes.push(b.length); for (const v of b) bytes.push(v) }
    bytes.push(0)
  }
  bytes.push(0x3b)
  writeFileSync(new URL(`../public/email/${file}`, import.meta.url), Buffer.from(bytes))
  console.log(file, `${w}x${h}`, `${kept.length} frames`, `${frames.reduce((s, f) => s + f.ms, 0) / 1000}s`, `${Math.round(bytes.length / 1024)} KB`)
}

// ---- the building, matching src/site/Building.jsx ----
// Wall edges sit at 12.5%, 82.5% and 88.75% of the width. The email's code row uses the same numbers.
const WALL = 70, SIDE = 462, SKY = 497
const SCENES = {
  person: 'M11 50c0-11 7-17 15-17s15 6 15 17z',
  pair: 'M5 50c0-9 5-15 12-15s11 5 12 15zM26 50c0-11 5-18 11-18s12 7 12 18z',
  desk: 'M12 22h24v16h-24zM22 38h4v5h-4zM5 43h42v4h-42z',
  plant: 'M20 38h14l-2 12h-10zM27 38c-9-3-12-11-11-17 7 2 11 8 11 17zM27 38c0-11 5-16 12-18 0 9-4 15-12 18zM26 36c-2-9 0-17 3-21 3 6 2 14-3 21z',
  lamp: 'M26 0h1.5v14h-1.5zM17 24c0-7 4-10 9.5-10s9.5 3 9.5 10zM5 45h42v4h-42z',
  shelf: 'M8 22h36v3h-36zM8 40h36v3h-36zM12 10h5v12h-5zM18 12h4v10h-4zM24 9h6v13h-6zM30 30h5v10h-5zM36 28h5v12h-5zM13 31h9v9h-9z',
}
const HEADS = { person: [[26, 24, 7]], pair: [[17, 26, 6], [37, 23, 6]] }
const ROOMS = ['plant', 'person', 'lamp', 'pair', 'desk', 'shelf', 'desk', 'person', 'plant', 'person']
const YOURS = 7
const K = 392 / 364

function windowAt(pic, i, light, up = 0) {
  const x = WALL + 25 + (i % 5) * 70, y = 106 + Math.floor(i / 5) * 76
  pic.box(x, y, 56, 53, mix(C.off, i === YOURS ? C.coral : C.sun, light))
  const ink = mix(C.face, C.navy, light)
  pic.fill(SCENES[ROOMS[i]], ink, x, y, K)
  for (const [cx, cy, r] of HEADS[ROOMS[i]] || []) pic.fill(circle(cx, cy - up, r), ink, x, y, K)
  pic.box(x - 3, y + 53, 62, 5, C.roof)
}

const H1 = 256
const STARS = [[28, 120], [44, 196], [112, 34], [206, 18], [300, 30], [400, 20], [528, 60], [518, 150], [540, 226], [20, 44]]
const base = new Picture(H1)
base.box(0, 0, WIDTH, H1, C.sky)
STARS.forEach(([x, y], i) => base.fill(circle(x, y, i % 3 ? 1.4 : 2), C.star))
base.fill(circle(468, 46, 27), C.moon)
base.box(116, 30, 74, 44, C.side).box(140, 14, 22, 18, C.side)
base.box(376, 8, 4, 68, C.roof).box(362, 24, 32, 3, C.roof).box(367, 36, 22, 3, C.roof)
base.box(WALL, 80, SIDE - WALL, H1 - 80, C.face)
base.fill([[[SIDE, 80], [SKY, 98], [SKY, H1], [SIDE, H1]]], C.side)
base.box(58, 70, 414, 16, C.roof)
base.fill([[[472, 70], [507, 88], [507, 103], [472, 86]]], C.roof)
for (const y of [124, 200]) base.fill([[[470, y], [489, y + 10], [489, y + 44], [470, y + 34]]], C.slit)

function building(light, { beacon = false, streak = null, nod = 0 } = {}) {
  const pic = base.copy()
  if (beacon) pic.fill(circle(378, 8, 4.5), C.coral)
  if (streak !== null) { const x = 250 - streak * 200, y = 8 + streak * 60; pic.fill([[[x, y], [x + 46, y - 15], [x + 1.5, y + 3]]], C.moon) }
  light.forEach((l, i) => windowAt(pic, i, l, i === YOURS ? nod : 0))
  return pic
}
{
  const frames = [], on = Array(10).fill(1)
  const add = (ms, look) => frames.push({ pic: building(on, look), ms })
  // First frame: everything lit, because some mail apps never play past it.
  add(1100)
  for (const nod of [2, 4, 2, 0, 2, 4, 2]) add(90, { nod, beacon: true })
  add(700); add(400, { beacon: true })
  for (const i of [4, 0, 9, 2, 5, 3, 8, 1, 6, 7]) { on[i] = 0.45; add(50); on[i] = 0; add(60) }
  add(250, { beacon: true })
  for (let s = 0; s <= 1.001; s += 0.125) add(60, { streak: s })
  add(200)
  for (const i of [8, 1, 5, 3, 6, 0, 9, 2, 4, 7]) { on[i] = 0.55; add(60); on[i] = 1; add(i === 4 ? 420 : 120) }
  add(400, { beacon: true })
  gif('building.gif', frames)
}

// ---- the street door, with someone arriving ----
const H2 = 124, FLOOR = 104
const TREE = 'M0 0c-26-24-26-66 2-86 28 20 30 64 6 86z'
const street = new Picture(H2)
street.box(0, 0, WIDTH, H2, C.sky)
street.box(WALL, 0, SIDE - WALL, 24, C.face).box(SIDE, 0, SKY - SIDE, FLOOR, C.side).box(WALL, 20, SIDE - WALL, FLOOR - 20, C.side)
street.box(96, 40, 92, 34, C.slit).box(344, 40, 92, 34, C.slit)
street.box(0, FLOOR, WIDTH, H2 - FLOOR, C.roof)
street.box(38, 70, 5, 34, C.roof).fill(TREE, C.far, 36, FLOOR - 6).box(38, 84, 5, 20, C.roof)
street.fill(TREE, C.tree, 516, FLOOR - 4).box(518, 80, 5, 24, C.roof)

function door(open, walker) {
  const pic = street.copy()
  const x = 223, y = 38, w = 86, half = w / 2
  pic.box(x, y, w, FLOOR - y, open ? C.glow : C.door)
  if (walker?.inside) person(pic, walker)
  if (open < 1) {
    const s = half * (1 - open)
    pic.box(x, y, s, FLOOR - y, C.door).box(x + w - s, y, s, FLOOR - y, C.door)
    pic.box(x + s - 2, y, 2, FLOOR - y, C.side).box(x + w - s, y, 2, FLOOR - y, C.side)
  }
  pic.fill([[[212, 14], [320, 14], [335, 38], [197, 38]]], C.coral)
  if (walker && !walker.inside) person(pic, walker)
  return pic
}
function person(pic, { x, step, colour = C.coral }) {
  const swing = Math.sin(step) * 7, bob = Math.abs(Math.cos(step)) * 1.6, foot = FLOOR + 6
  for (const s of [swing, -swing]) pic.fill([[[x - 2.6, foot - 18], [x + 2.6, foot - 18], [x + s + 2.6, foot], [x + s - 2.6, foot]]], colour)
  pic.fill('M-10 0c0-17 4-25 10-25s10 8 10 25z', colour, x, foot - 14 - bob)
  pic.fill(circle(0, 0, 6.5), colour, x, foot - 46 - bob)
}
{
  const frames = [], add = (ms, open, walker) => frames.push({ pic: door(open, walker), ms })
  const walk = (from, to) => { for (let x = from; x < to; x += 7) add(80, 0, { x, step: x / 7 * 0.9 }) }
  walk(150, 252)
  for (const o of [0.35, 0.7, 1]) add(80, o, { x: 252, step: 0 })
  for (const x of [257, 262, 266]) add(110, 1, { x, step: x, inside: true, colour: C.navy })
  add(500, 1, { x: 266, step: 0, inside: true, colour: C.navy })
  for (const o of [0.7, 0.35, 0]) add(80, o, { x: 266, step: 0, inside: true, colour: C.navy })
  add(1800, 0)
  walk(-18, 150)
  gif('door.gif', frames)
}
