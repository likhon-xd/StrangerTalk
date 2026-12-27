# Safety and moderation

## Product boundaries

- StrangerTalk is intended for adults (18+). Anonymous Firebase Authentication does not
  establish age or identity.
- Public browser voice matching is enabled. Anonymous authentication does not verify age or
  identity, and an age declaration alone is not age verification.
- One-tap matching connects a user with a random stranger automatically; no invite code,
  moderator room, public user directory, profile map, precise location, or contact details are
  exposed.
- No default audio recording, public messages, images, or file sharing.
- The app shows an aggregate online count only. An authorized room peer receives the opaque
  Firebase UID needed for WebRTC membership and signaling; it is not displayed as a profile.

## In-room actions

- **Leave** stops audio and removes room membership.
- **Block** closes the room and prevents the same pair from being matched again by this Worker.
- **Report** submits a reason and optional 300-character note. Only moderator-claim accounts
  can retrieve and resolve queued reports.
- Block and Report controls are active-peer-only. They are hidden while waiting for a peer,
  after disconnect/stranger-left, and after blocking.
- **Live captions** are optional in the browser and require both peers to opt in. Recognition
  runs on-device, caption text uses a peer-to-peer WebRTC DataChannel, and captions are not
  saved or sent to the Worker. Unsupported browser/device/language combinations remain voice-only.
  Android also exposes this mutual-consent control and uses the same DataChannel transport.
  It requires API 31+ and on-device recognition support; unsupported devices remain voice-only.
- **Review** is offered automatically when the stranger leaves, and remains available in the
  current/new conversation and on the home screen until submitted. Reviews contain a 1–5
  rating and an optional 300-character note; they are not displayed publicly and do not contain
  audio. The Worker stores reviews in the room record, which expires after 48 hours and is
  removed when the Worker next handles a request. A locally pending review ID is cleared after
  a successful submission.
- **Safety & help** remains available during a conversation.

Reports are stored in the Cloudflare Durable Object and currently have no moderator UI or
automatic retention policy. A staffed review process, retention schedule, escalation path,
and deletion procedures are release requirements.

## Matching and waiting rooms

The first unmatched caller waits in a hidden pending room record; when the next caller
requests a match, the Worker joins them into that room. Pending waiting rooms left without a
presence heartbeat are pruned after a short grace period, and blocked pairs are excluded from
matching. Room records expire after 48 hours, while closed conversations remain readable only
to their prior participants so they can submit a review.

## Audio and privacy

Microphone access is requested in context. Audio is peer-to-peer WebRTC media protected by
SRTP; no audio is recorded or stored by this app or Worker. ICE can reveal network-address
information to the other peer. Do not claim end-to-end privacy beyond WebRTC's actual
transport and configuration.

## Data handled

| Data | Purpose | Access |
| --- | --- | --- |
| Anonymous Firebase UID | Membership, moderation, and rate limits | Worker; room peer context only |
| Presence heartbeat | Aggregate online count and waiting-room cleanup | Worker only |
| Room state and signaling data | Authorization and WebRTC lifecycle | Current or prior participants through Worker |
| ICE candidates / SDP | WebRTC connection negotiation | Room peers through signaling Worker |
| Reports / blocks | Abuse response and preventing repeat matches | Reports: moderator claim; blocks: Worker |
| Session reviews | Private service-quality feedback | Worker; not publicly displayed |
| Pending review room ID | Local reminder until review is submitted | Android app local storage |
| Download metadata | Background APK update via GitHub Releases | Android DownloadManager / app storage |
| Audio | Live conversation | Connected WebRTC peers; not stored |
| Browser captions | Optional live text after mutual consent | Captions: peer-to-peer DataChannel only; recognition/text not saved |

Complete safeguarding, legal, privacy, and app-store policy reviews before public release.
