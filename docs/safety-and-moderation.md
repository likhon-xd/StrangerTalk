# Safety and moderation

## Product boundaries

- No unrestricted anonymous random matching for minors.
- One-tap matching is limited to rooms opened by a moderator account; invite-only rooms are
  also available.
- No public user directory, profile map, precise location, or contact details.
- No default audio recording, public messages, images, or file sharing.
- Anonymous Firebase Authentication does not establish age or identity.

The app shows an aggregate online count only. An authorized room peer receives the opaque
Firebase UID needed for WebRTC membership and signaling; it is not displayed as a profile.

## In-room actions

- **Leave** stops audio and removes room membership.
- **Block** closes the room and prevents the same pair from being matched again by this Worker.
- **Report** submits a reason and optional 300-character note. Only moderator-claim accounts
  can retrieve and resolve queued reports.
- **Review** is offered when another participant leaves and remains available from the home
  screen until submitted. Reviews contain a 1–5 rating and an optional 300-character note;
  they are not displayed publicly and do not contain audio. The Worker stores reviews in the
  room record, which expires after 48 hours and is removed when the Worker next handles a
  request.
- **Safety & help** remains available during a conversation.

Reports are stored in the Cloudflare Durable Object and currently have no moderator UI or
automatic retention policy. A staffed review process, retention schedule, escalation path,
and deletion procedures are release requirements.

## Audio and privacy

Microphone access is requested in context. Audio is peer-to-peer WebRTC media protected by
SRTP; no audio is recorded or stored by this app or Worker. ICE can reveal network-address
information to the other peer. Do not claim end-to-end privacy beyond WebRTC's actual
transport and configuration.

## Data handled

| Data | Purpose | Access |
| --- | --- | --- |
| Anonymous Firebase UID | Membership, moderation, and rate limits | Worker; room peer context only |
| Presence heartbeat | Aggregate online count and moderator availability | Worker only |
| Room state / invite code | Authorization and signaling lifecycle | Current members through Worker |
| ICE candidates / SDP | WebRTC connection negotiation | Room peers through signaling Worker |
| Reports / blocks | Abuse response and preventing repeat matches | Reports: moderator claim; blocks: Worker |
| Session reviews | Private service-quality feedback | Worker; not publicly displayed |
| Audio | Live conversation | Connected WebRTC peers; not stored |

Complete safeguarding, legal, privacy, and app-store policy reviews before public release.
