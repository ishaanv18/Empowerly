import { useEffect, useRef, useState } from 'react'
import { useNavigate, useParams } from 'react-router-dom'
import { Mic, MicOff, MonitorUp, PhoneOff, Video, VideoOff } from 'lucide-react'
import { api } from '../../lib/api'
import { useApi } from '../../lib/useApi'
import { useAuth, useToast } from '../../lib/providers'
import { touch } from '../../lib/session'
import { dateTime } from '../../lib/format'
import { Avatar, Button, Load, useAction } from '../../ui'
import { createCall } from '../call'

function Tile({ stream, name, muted, mirror, note, off }) {
  const ref = useRef(null)
  useEffect(() => { if (ref.current && ref.current.srcObject !== stream) ref.current.srcObject = stream || null }, [stream])
  return <figure className={off ? 'off' : ''}><video ref={ref} autoPlay playsInline muted={muted} className={mirror ? 'mirror' : ''} /><Avatar name={name} size={84} /><figcaption>{name}{note && `, ${note}`}</figcaption></figure>
}

export default function MeetingRoom() {
  const { link } = useParams()
  const meeting = useApi(() => api.meetings.byLink(link), [link], { fresh: true })
  const [inside, setInside] = useState(false)
  const nav = useNavigate()
  return (
    <main className="call-page">
      <Load of={meeting}>
        {(m) => m.status === 'ENDED' || m.status === 'CANCELLED' ? (
          <div className="lobby"><h1>This meeting is over</h1><Button onClick={() => nav('/app/meetings')}>Back to meetings</Button></div>
        ) : inside ? <InCall m={m} leave={() => nav('/app/meetings')} /> : (
          <div className="lobby">
            <h1>{m.title}</h1>
            <p>{dateTime(m.scheduledTime)}, hosted by {m.hostName}</p>
            <p>Your browser will ask for your camera and microphone. You can join without them.</p>
            <div className="actions"><Button onClick={() => setInside(true)}>Join the call</Button><Button kind="quiet" onClick={() => nav('/app/meetings')}>Not now</Button></div>
          </div>
        )}
      </Load>
    </main>
  )
}

function InCall({ m, leave }) {
  const { user } = useAuth()
  const toast = useToast()
  const [run] = useAction()
  const [peers, setPeers] = useState([])
  const [state, setState] = useState('connecting')
  const [stream, setStream] = useState(null)
  const [mic, setMic] = useState(false)
  const [cam, setCam] = useState(false)
  const [screen, setScreen] = useState(null)
  const call = useRef(null)
  const live = useRef({ stream: null, screen: null })

  // Being in a call counts as activity, so nobody is signed out in the middle of one
  useEffect(() => { touch(); const t = setInterval(touch, 60000); return () => clearInterval(t) }, [])

  useEffect(() => {
    let gone = false
    ;(async () => {
      let s = null
      try { s = await navigator.mediaDevices.getUserMedia({ audio: true, video: true }) } catch {
        try { s = await navigator.mediaDevices.getUserMedia({ audio: true }) } catch { if (!gone) toast('Joined without a camera or microphone.', 'bad') }
      }
      if (gone) return s?.getTracks().forEach((t) => t.stop())
      live.current.stream = s
      setStream(s)
      setMic(!!s?.getAudioTracks().length)
      setCam(!!s?.getVideoTracks().length)
      try { await api.meetings.join(m.id, m.meetingLink) } catch (e) {
        if (gone) return
        toast(e.message, 'bad')
        return leave()
      }
      if (gone) return
      call.current = createCall({ meetingId: m.id, me: user, stream: s, onPeers: setPeers, onState: (s) => {
        if (s !== 'refused') return setState(s)
        toast('You can’t join this call. Sign in again, or ask the host for an invitation.', 'bad')
        leave()
      } })
    })()
    const bye = () => call.current?.close()
    window.addEventListener('pagehide', bye)
    return () => {
      gone = true
      window.removeEventListener('pagehide', bye)
      if (call.current) { call.current.close(); call.current = null; api.meetings.leave(m.id).catch(() => {}) }
      Object.values(live.current).forEach((x) => x?.getTracks().forEach((t) => t.stop()))
      live.current = { stream: null, screen: null }
    }
  }, [m.id]) // eslint-disable-line react-hooks/exhaustive-deps

  const flip = (kind, on, set) => { live.current.stream?.[kind]().forEach((t) => (t.enabled = !on)); set(!on) }
  const stopShare = () => {
    live.current.screen?.getTracks().forEach((t) => t.stop())
    live.current.screen = null
    setScreen(null)
    call.current?.setVideo(live.current.stream?.getVideoTracks()[0] || null)
  }
  const share = async () => {
    if (screen) return stopShare()
    try {
      const s = await navigator.mediaDevices.getDisplayMedia({ video: true })
      live.current.screen = s
      s.getVideoTracks()[0].onended = stopShare
      call.current?.setVideo(s.getVideoTracks()[0])
      setScreen(s)
    } catch { /* The person closed the picker. */ }
  }
  const end = async () => { if (await run('end', () => api.meetings.end(m.id), 'Meeting ended for everyone.')) leave() }
  const hasMic = !!stream?.getAudioTracks().length
  const hasCam = !!stream?.getVideoTracks().length
  return (
    <div className="call-room">
      <header><h1>{m.title}</h1><span role="status">{state === 'live' ? `${peers.length + 1} here` : state === 'connecting' ? 'Connecting' : 'Reconnecting'}</span></header>
      <div className={`tiles n${Math.min(peers.length + 1, 5)}`}>
        <Tile stream={screen || stream} name="You" muted mirror={!screen} off={!screen && !cam} note={screen ? 'sharing your screen' : ''} />
        {peers.map((p) => <Tile key={p.id} stream={p.stream} name={p.name || 'Guest'} note={p.state === 'connected' ? '' : 'connecting'} off={p.state !== 'connected'} />)}
      </div>
      <footer>
        <button type="button" disabled={!hasMic} aria-pressed={mic} onClick={() => flip('getAudioTracks', mic, setMic)}>{mic ? <Mic /> : <MicOff />}{mic ? 'Mute' : 'Unmute'}</button>
        <button type="button" disabled={!hasCam} aria-pressed={cam} onClick={() => flip('getVideoTracks', cam, setCam)}>{cam ? <Video /> : <VideoOff />}{cam ? 'Stop camera' : 'Start camera'}</button>
        {navigator.mediaDevices?.getDisplayMedia && <button type="button" aria-pressed={!!screen} onClick={share}><MonitorUp />{screen ? 'Stop sharing' : 'Share screen'}</button>}
        <button type="button" className="hang" onClick={leave}><PhoneOff />Leave</button>
        {m.hostId === user.id && <button type="button" onClick={end}><PhoneOff />End for all</button>}
      </footer>
    </div>
  )
}
