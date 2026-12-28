/** Bold names inside a line. Everything stays text, so nothing an AI writes can run as code. */
const Line = ({ text }) => text.split(/\*\*(.+?)\*\*/g).map((t, i) => (i % 2 ? <strong key={i}>{t}</strong> : t))

/** Turns an AI answer into paragraphs and lists. Headings and rules it wasn't meant to use become plain lines. */
export default function Reply({ text }) {
  const blocks = []
  for (const raw of text.split('\n')) {
    const line = raw.trim()
    if (!line || /^([-*_])\1{2,}$/.test(line)) { blocks.push(null); continue }
    const item = line.match(/^(?:(\d+)[.)]|[-*•])\s+(.*)$/)
    const kind = item ? (item[1] ? 'ol' : 'ul') : 'p'
    const last = blocks.findLast(Boolean)
    if (item && last?.kind === kind) last.lines.push(item)
    else blocks.push({ kind, lines: [item || line.replace(/^#+\s*/, '')] })
  }
  return (
    <div className="reply">
      {blocks.filter(Boolean).map(({ kind: Tag, lines }, i) => Tag === 'p'
        ? <p key={i}><Line text={lines[0]} /></p>
        : <Tag key={i}>{lines.map((l, j) => <li key={j}><b aria-hidden="true">{l[1] ? `${l[1]}.` : '•'}</b><span><Line text={l[2]} /></span></li>)}</Tag>)}
    </div>
  )
}
