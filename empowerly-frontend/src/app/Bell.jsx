import { useEffect, useState } from 'react'
import { Link, useLocation } from 'react-router-dom'
import { Bell as Icon } from 'lucide-react'
import { api } from '../lib/api'
import { useApi } from '../lib/useApi'
import { dateTime } from '../lib/format'
import { Empty, Modal } from '../ui'

/** One set of notifications for both bells: the menu's on a computer and the top bar's on a phone. */
export function useBell(userId) {
  const { pathname } = useLocation()
  const bell = useApi(() => api.bell.view(), [userId], { every: 60000 })
  const [shown, setShown] = useState(null)
  useEffect(() => { bell.reload() }, [pathname]) // eslint-disable-line react-hooks/exhaustive-deps
  const open = async () => {
    const items = bell.data?.items || []
    // Kept as they were, so new ones stay marked while the list is open
    setShown(items)
    if (!bell.data?.unread || !items.length) return
    try { bell.setData(await api.bell.read(items[0].createdAt)) } catch { /* They stay unread, and the next look tries again */ }
  }
  const list = (
    <Modal open={!!shown} onClose={() => setShown(null)} title="Notifications">
      {shown?.length ? (
        <ul className="bell-list">
          {shown.map((n) => (
            <li key={n.id} className={n.read ? '' : 'new'}>
              <Link to={n.link} onClick={() => setShown(null)}><strong>{n.text}</strong><span>{!n.read && 'New. '}{dateTime(n.createdAt)}</span></Link>
            </li>
          ))}
        </ul>
      ) : <Empty title="Nothing yet">Announcements, requests, answers, payslips, meeting invites and sign-ins from a new browser show up here.</Empty>}
    </Modal>
  )
  return { unread: bell.data?.unread || 0, open, list }
}

export const BellButton = ({ bell }) => (
  <button type="button" className="icon-btn bell" onClick={bell.open} aria-label={bell.unread ? `Notifications, ${bell.unread} new` : 'Notifications'}>
    <Icon size={20} aria-hidden="true" />{bell.unread > 0 && <b aria-hidden="true">{bell.unread > 9 ? '9+' : bell.unread}</b>}
  </button>
)
