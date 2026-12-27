# WebRTC audio and signaling

WebRTC carries live audio directly between matched peers. Cloudflare Workers and a Durable
Object relay room signaling and speaking-turn events, not audio. The Android client uses
`io.getstream:stream-webrtc-android`; the browser client uses the browser's WebRTC APIs. Both
keep WebRTC encryption enabled (SRTP).

The public browser voice client provides random matching and a private-room UI. Its room header
shows finding/waiting/connected/stranger-left status, and active rooms hide the marketing
how-it-works, safety, and footer content. Android provides the corresponding private-room status
and controls, plus a persistent dark/light theme preference shared across app screens.

When browser speech recognition and an on-device `processLocally` implementation are available,
both peers may independently opt in to live captions. Recognition starts only when both consent
and the local PTT state is transmitting. Caption text is sent peer-to-peer through a dedicated
WebRTC DataChannel, never through the Worker, audio media, or storage. Unsupported
browser/device/language combinations remain voice-chat-only and must not start recognition or
remote recognition. Android exposes the on-device `SpeechRecognizer` control in RoomScreen and
uses a dedicated WebRTC DataChannel for caption text. The Android path requires API 31+ plus
`SpeechRecognizer.isOnDeviceRecognitionAvailable`; API 33+ also checks installed language support.
Recognition starts only after both peers consent and PTT transmits, and stops on release, leave,
block, disconnect, or lifecycle teardown. Unsupported devices remain voice-only.

## Connection flow

1. Firebase Anonymous Auth supplies an ID token; the Worker verifies it.
2. The user taps **Start Talking**; `POST /v1/rooms/match` either joins an existing pending
   stranger room (making it active) or creates a hidden pending waiting slot for the user.
3. When the room becomes active, the client derives the offerer deterministically from UID
   ordering, fetches ICE server configuration, opens an authenticated Worker WebSocket, creates
   a disabled local audio track, and negotiates SDP.
4. SDP offers/answers and ICE candidates are validated, stored for late-joining peers, and
   relayed to the other room member.
5. Once the peer connection is active, the push-to-talk state machine enables audio only for
   the user holding the server-arbitrated speaking turn. Pressing requests the lease; releasing
   returns it and disables the local track. The browser renews the short speaking lease while
   the control remains held.

The browser's WebSocket API cannot set an `Authorization` header. It offers the Firebase ID token
as a `firebase.<token>` WebSocket subprotocol; the Worker validates the token and selects the
non-secret `strangertalk-v1` subprotocol. Browser HTTP requests use the normal Bearer token header
and the Worker allows CORS only from the configured Pages origin and local Vite development.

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

- Android requests microphone permission when the user first tries to talk.
- The browser asks for microphone access after the user confirms the adult-preview notice and
  starts a conversation; its audio track remains disabled until the server grants a speaking turn.
- The audio track is initially disabled and enabled only while the controller's gates are
  satisfied.
- Release, cancel, focus loss, backgrounding, room exit, and disconnect stop transmission.
- Room membership and speaking turns are checked by the Worker; room IDs are not credentials.
- When a peer leaves or their socket closes, the Worker closes the room and the remaining client
  receives `room-closed` plus a closed snapshot, triggering the review prompt.
- No audio is stored. Reports contain only a reason code and an optional, length-limited note.

The current transport has no guaranteed reconnect path and depends on available STUN/TURN
service. Exercise network handoff, peer disconnect, Bluetooth/audio routing, and TURN fallback
on real devices before release.
