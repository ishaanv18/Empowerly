import { Client } from '@stomp/stompjs'
import SockJS from 'sockjs-client'
import { WS_URL } from '../lib/api'
import { readSession } from '../lib/session'

const ICE = [{ urls: 'stun:stun.l.google.com:19302' }]

/**
 * A mesh call. The newcomer says "join"; everyone already in the room sends them an offer.
 * All signals share one topic, so each message carries from/to and we ignore what isn't ours.
 */
export function createCall({ meetingId, me, stream, onPeers, onState }) {
  const peers = new Map()
  const from = `${me.id}:${Math.random().toString(36).slice(2, 8)}` // the same person may join from two tabs
  let video = stream?.getVideoTracks()[0] || null
  let closed = false
  const show = () => !closed && onPeers([...peers.values()].map(({ id, name, stream, state }) => ({ id, name, stream, state })))

  const client = new Client({
    webSocketFactory: () => new SockJS(WS_URL),
    reconnectDelay: 3000,
    // Read it each time, so a reconnect uses the current sign-in.
    beforeConnect: (c) => { c.connectHeaders = { Authorization: `Bearer ${readSession()?.token || ''}` } },
    // The server only sends an error when it refuses us. Trying again would not help.
    onStompError: () => {
      if (closed) return
      client.deactivate()
      onState('refused')
    },
    onConnect: () => {
      onState('live')
      client.subscribe(`/topic/meeting/${meetingId}`, (f) => receive(JSON.parse(f.body)).catch((e) => console.warn('Call signal failed', e)))
      send('join', null, { name: me.name })
    },
    onWebSocketClose: () => !closed && onState('reconnecting'),
  })
  const send = (kind, to, data) => client.connected && client.publish({ destination: `/app/meeting/${meetingId}/${kind}`, body: JSON.stringify({ type: kind, from, to, data }) })

  function drop(id) {
    peers.get(id)?.pc.close()
    peers.delete(id)
    show()
  }
  function open(id, name) {
    peers.get(id)?.pc.close()
    const pc = new RTCPeerConnection({ iceServers: ICE })
    const p = { id, name, pc, stream: new MediaStream(), waiting: [], state: 'connecting' }
    peers.set(id, p)
    pc.ontrack = (e) => { p.stream.addTrack(e.track); show() }
    pc.onicecandidate = (e) => e.candidate && send('ice-candidate', id, e.candidate.toJSON())
    pc.onconnectionstatechange = () => {
      p.state = pc.connectionState
      if (p.state === 'failed') return peers.get(id) === p && drop(id)
      show()
    }
    show()
    return p
  }
  // Both sides always get one audio and one video lane, so screen sharing works without a camera.
  function lanes(p) {
    const audio = stream?.getAudioTracks()[0] || null
    p.pc.getTransceivers().forEach((t) => {
      t.direction = 'sendrecv'
      t.sender.replaceTrack(t.receiver.track.kind === 'audio' ? audio : video)
    })
  }
  const settle = async (p) => { for (const c of p.waiting.splice(0)) await p.pc.addIceCandidate(c) }

  async function receive(m) {
    if (closed || m.from === from || (m.to && m.to !== from)) return
    if (m.type === 'user-joined') {
      const p = open(m.from, m.data?.name)
      p.pc.addTransceiver('audio')
      p.pc.addTransceiver('video')
      lanes(p)
      await p.pc.setLocalDescription(await p.pc.createOffer())
      send('offer', m.from, { sdp: p.pc.localDescription.sdp, name: me.name })
    } else if (m.type === 'offer') {
      const p = open(m.from, m.data.name)
      await p.pc.setRemoteDescription({ type: 'offer', sdp: m.data.sdp })
      lanes(p)
      await p.pc.setLocalDescription(await p.pc.createAnswer())
      send('answer', m.from, { sdp: p.pc.localDescription.sdp })
      await settle(p)
    } else if (m.type === 'answer') {
      const p = peers.get(m.from)
      if (!p) return
      await p.pc.setRemoteDescription({ type: 'answer', sdp: m.data.sdp })
      await settle(p)
    } else if (m.type === 'ice-candidate') {
      const p = peers.get(m.from)
      if (!p) return
      if (p.pc.remoteDescription) await p.pc.addIceCandidate(m.data)
      else p.waiting.push(m.data)
    } else if (m.type === 'user-left') drop(m.from)
  }

  client.activate()
  return {
    setVideo(track) {
      video = track
      peers.forEach((p) => p.pc.getTransceivers().forEach((t) => t.receiver.track.kind === 'video' && t.sender.replaceTrack(track)))
    },
    close() {
      if (closed) return
      send('leave', null, null)
      closed = true
      peers.forEach((p) => p.pc.close())
      peers.clear()
      client.deactivate()
    },
  }
}
