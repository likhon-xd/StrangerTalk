# WebRTC audio and signaling

WebRTC carries live audio directly between authorized room peers. Cloudflare Workers and a
Durable Object relay room signaling and speaking-turn events, not audio. The Android client
uses `io.getstream:stream-webrtc-android`, prefers Opus in SDP, and keeps WebRTC encryption
enabled (SRTP).

## Connection flow

1. Firebase Anonymous Auth supplies an ID token; the Worker verifies it.
2. The Worker validates invite membership or matches the user to a pending moderator-hosted
   room and returns the peer UID and offerer role.
3. Android fetches ICE server configuration, opens an authenticated Worker WebSocket, creates
   a disabled local audio track, and negotiates SDP.
4. SDP offers/answers and ICE candidates are validated and relayed to the other room member.
5. Once the peer connection is active, the push-to-talk state machine enables audio only for
   the user holding the server-arbitrated speaking turn.

## ICE and latency

The Worker returns Google's public STUN endpoint by default. Optionally configure a TURN
REST-compatible relay using `TURN_URL` and `TURN_SHARED_SECRET`; the Worker creates
UID-specific 15-minute credentials. TURN is necessary for some restrictive networks and is
not included or hosted by this repository.

WebRTC normally prefers direct UDP media and uses Opus/SRTP. Network conditions, device
processing, ICE/TURN routing, and congestion determine delay. **Sub-500 ms cannot be
guaranteed.** Signaling WebSockets do not carry or record audio. ICE candidates can expose
network addresses to the connected peer.

## Lifecycle and safety

- Microphone permission is requested only when the user attempts to talk.
- The audio track is initially disabled and enabled only while the controller's gates are
  satisfied.
- Release, cancel, focus loss, app backgrounding, room exit, and disconnect stop transmission.
- Room membership and speaking turns are checked by the Worker; room IDs are not credentials.
- No audio is stored. Reports contain only a reason code and an optional, length-limited note.

The current transport has no guaranteed reconnect path and depends on available STUN/TURN
service. Exercise network handoff, peer disconnect, Bluetooth/audio routing, and TURN fallback
on real devices before release.
