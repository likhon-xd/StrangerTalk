import { signInAnonymously, type User } from "firebase/auth";
import { WorkerApi, type RoomSnapshot } from "./api";
import { createBrowserAuth, missingFirebaseSettings, workerApiUrl } from "./firebase";
import { VoiceRoom, type VoiceState } from "./voice";
import {
  createOnDeviceCaptionRecognition,
  hasOnDeviceCaptionRecognition,
  type OnDeviceCaptionRecognition,
} from "./captions";
import "./style.css";

const root = document.querySelector<HTMLDivElement>("#app");
if (!root) throw new Error("The application root element is missing.");

root.innerHTML = `
  <div class="site-shell">
    <header class="site-header">
      <a class="brand" href="#home" aria-label="StrangerTalk home">
        <span class="brand-mark" aria-hidden="true">
          <svg viewBox="34 27 40 60" focusable="false">
            <path d="M54 30a8 8 0 0 0-8 8v18a8 8 0 0 0 16 0V38a8 8 0 0 0-8-8zM40 44a2.5 2.5 0 0 0-2.5 2.5v7a16.5 16.5 0 0 0 33 0v-7a2.5 2.5 0 0 0-5 0v7a11.5 11.5 0 0 1-23 0v-7A2.5 2.5 0 0 0 40 44zM54 68v8M44 76h20" />
          </svg>
        </span>
        <span>StrangerTalk</span>
      </a>
      <div class="header-actions">
        <div id="header-session-status" class="header-session-status" role="status" aria-live="polite" hidden>
          <span id="header-session-dot" class="header-session-dot" aria-hidden="true"></span>
          <span id="header-session-state">Finding a stranger</span>
          <span id="header-online-count" class="header-online-count">Checking</span>
        </div>
        <button id="theme-toggle" class="theme-toggle" type="button" aria-label="Switch to light theme">
          <svg class="theme-icon-sun" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
            <circle cx="12" cy="12" r="4" />
            <path d="M12 2v2m0 16v2M4.93 4.93l1.42 1.42m11.3 11.3 1.42 1.42M2 12h2m16 0h2M4.93 19.07l1.42-1.42m11.3-11.3 1.42-1.42" />
          </svg>
          <svg class="theme-icon-moon" viewBox="0 0 24 24" aria-hidden="true" focusable="false">
            <path d="M20.5 15.5A8.5 8.5 0 0 1 8.5 3.5 8.5 8.5 0 1 0 20.5 15.5Z" />
          </svg>
        </button>
        <button id="install-button" class="button button-secondary button-small install-button" type="button" hidden>
          Install app
        </button>
        <a class="header-link" href="#safety">Safety first</a>
      </div>
    </header>

    <main>
      <section id="home-screen" class="hero">
        <div class="hero-copy">
          <p class="eyebrow">VOICE CHAT IS LIVE</p>
          <h1>Talk to a<br /><span>complete stranger.</span></h1>
          <p class="lead">Join a public voice match, take turns speaking, and leave whenever you want.</p>
          <p id="auth-status" class="auth-status" role="status" aria-live="polite">Starting a private session…</p>
          <div class="online-card" aria-live="polite">
            <span class="online-dot" aria-hidden="true"></span>
            <span><strong id="online-count">Checking</strong> <span id="online-count-label">people online</span></span>
            <span class="aggregate-label">aggregate only</span>
          </div>
          <div id="setup-notice" class="notice notice-warning" role="status" hidden></div>
          <button id="start-button" class="button button-primary" type="button" disabled aria-describedby="voice-unavailable-note">
            Start talking →
          </button>
          <p id="voice-unavailable-note" class="fine-print" role="status">
            Don't share personal information. Leave, block, or report at any time.
          </p>
        </div>

        <aside class="hero-art" aria-label="Push-to-talk illustration">
          <div class="ring ring-outer"></div>
          <div class="ring ring-middle"></div>
          <div class="radio-orb"><span aria-hidden="true">◉</span></div>
          <p class="art-caption">PRESS <span>·</span> TALK <span>·</span> RELEASE</p>
        </aside>
      </section>

      <section id="room-screen" class="room-panel" hidden aria-labelledby="room-title">
        <div class="room-topline">
          <div>
            <p class="eyebrow">PRIVATE VOICE SESSION</p>
            <h2 id="room-title">Your conversation</h2>
          </div>
          <button id="leave-button" class="button button-danger button-small" type="button">Leave room</button>
        </div>
        <div class="room-state-card">
          <span id="room-state-dot" class="state-dot" aria-hidden="true"></span>
          <div>
            <p id="room-state" class="room-state" role="status" aria-live="polite">Finding a stranger</p>
            <p id="room-detail" class="room-detail">Hang tight. You can leave at any time.</p>
          </div>
        </div>
        <audio id="remote-audio" autoplay playsinline></audio>
        <button id="enable-audio" class="button button-secondary" type="button" hidden>Enable audio</button>
        <button id="ptt-button" class="ptt-button" type="button" disabled aria-pressed="false">
          <span class="ptt-icon" aria-hidden="true">●</span>
          <span id="ptt-label">CONNECTING</span>
          <span class="ptt-hint">HOLD TO TALK</span>
        </button>
        <div class="caption-controls">
          <button id="caption-toggle" class="button button-secondary" type="button" aria-pressed="false">
            Enable on-device captions
          </button>
          <p id="caption-note" class="fine-print" role="status" aria-live="polite">
            Optional. Both people must agree. Captions stay on this device and in this session only.
          </p>
          <div id="caption-transcript" class="caption-transcript" aria-live="polite" hidden>
            <p><strong>You</strong><span id="local-caption"></span></p>
            <p><strong>Stranger</strong><span id="remote-caption"></span></p>
          </div>
        </div>
        <p id="room-notice" class="notice" role="status" aria-live="polite" hidden></p>
        <div id="room-actions" class="room-actions" hidden>
          <button id="block-button" class="text-button" type="button">Block participant</button>
          <button id="report-button" class="text-button" type="button">Report</button>
        </div>
        <form id="report-form" class="report-form" hidden>
          <h3>Report this conversation</h3>
          <p>Only the selected reason and optional note are sent. Audio is never recorded.</p>
          <label for="report-reason">Reason</label>
          <select id="report-reason" required>
            <option value="harassment">Harassment or bullying</option>
            <option value="hate_speech">Hate speech</option>
            <option value="threats">Threats or safety concern</option>
            <option value="inappropriate">Inappropriate content</option>
            <option value="other">Something else</option>
          </select>
          <label for="report-details">Short note (optional)</label>
          <textarea id="report-details" maxlength="300" rows="3"></textarea>
          <div class="report-actions">
            <button id="report-cancel" class="button button-secondary" type="button">Cancel</button>
            <button id="report-submit" class="button button-primary" type="submit">Send report</button>
          </div>
        </form>
      </section>

      <section class="how-it-works">
        <p class="eyebrow">A DIFFERENT KIND OF CHAT</p>
        <div class="steps">
          <article><span>01</span><h3>Start a match</h3><p>Join a public random voice room and wait for another person.</p></article>
          <article><span>02</span><h3>Take your turn</h3><p>Hold the button to speak. Let go to listen again.</p></article>
          <article><span>03</span><h3>Stay in control</h3><p>Leave, block, or report from the conversation screen.</p></article>
        </div>
      </section>

      <section id="safety" class="safety-panel">
        <div>
          <p class="eyebrow">SAFETY & PRIVACY</p>
          <h2>Talk thoughtfully.<br />Leave whenever you want.</h2>
        </div>
        <ul>
          <li>Public random matching is enabled. Use the block and report controls if needed.</li>
          <li>Anonymous Firebase sign-in does not verify age or identity.</li>
          <li>No audio recording, public user directory, or precise location display.</li>
          <li>Microphone access is requested only when you start a voice match.</li>
          <li>Reports should be reviewed by a staffed moderation process; reporting does not verify age or identity.</li>
        </ul>
      </section>
    </main>

    <footer class="site-footer">
      <div class="footer-info">
        <a class="brand brand-footer" href="#home" aria-label="StrangerTalk home">
          <span class="brand-mark" aria-hidden="true">
            <svg viewBox="34 27 40 60" focusable="false">
              <path d="M54 30a8 8 0 0 0-8 8v18a8 8 0 0 0 16 0V38a8 8 0 0 0-8-8zM40 44a2.5 2.5 0 0 0-2.5 2.5v7a16.5 16.5 0 0 0 33 0v-7a2.5 2.5 0 0 0-5 0v7a11.5 11.5 0 0 1-23 0v-7A2.5 2.5 0 0 0 40 44zM54 68v8M44 76h20" />
            </svg>
          </span>
          <span>StrangerTalk</span>
        </a>
        <p>Meet someone new. Press. Talk. Release. Listen.</p>
      </div>
      <nav class="footer-links" aria-label="Site links">
        <ul>
          <li><a href="#safety">Chat safely</a></li>
          <li><a href="https://github.com/likhon-oss/StrangerTalk/releases" target="_blank" rel="noopener noreferrer">Apps</a></li>
          <li><a href="https://t.me/StrangerTalkBD" target="_blank" rel="noopener noreferrer">Help</a></li>
          <li><a href="https://github.com/likhon-oss/StrangerTalk/issues/new/choose" target="_blank" rel="noopener noreferrer">Feedback</a></li>
          <li><a href="https://github.com/likhon-oss/StrangerTalk/releases" target="_blank" rel="noopener noreferrer">Updates</a></li>
          <li><a href="https://github.com/likhon-oss/StrangerTalk#safety-boundaries" target="_blank" rel="noopener noreferrer">Terms</a></li>
          <li><a href="https://github.com/likhon-oss/StrangerTalk/blob/main/docs/safety-and-moderation.md#audio-and-privacy" target="_blank" rel="noopener noreferrer">Privacy</a></li>
        </ul>
      </nav>
      <nav class="footer-social" aria-label="Community">
        <a href="https://t.me/StrangerTalkBD" target="_blank" rel="noopener noreferrer" aria-label="Telegram community">
          <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
            <path d="M22 3.6a1.6 1.6 0 0 0-1.7-.3L2.4 10.2c-1.2.5-1.1 2.2.2 2.6l4.5 1.4 1.7 5.4a1.4 1.4 0 0 0 2.4.5l2.6-3.1 4.6 3.4a1.5 1.5 0 0 0 2.3-.9l2.8-14.3a1.6 1.6 0 0 0-.5-1.6ZM9 13.8l8.9-6.1-7.1 7.5-.3 2.6-1.5-4.8Z" />
          </svg>
          <span>Telegram</span>
        </a>
        <a href="https://github.com/likhon-oss/StrangerTalk" target="_blank" rel="noopener noreferrer" aria-label="StrangerTalk on GitHub">
          <svg viewBox="0 0 24 24" aria-hidden="true" focusable="false">
            <path d="M12 .8a11.2 11.2 0 0 0-3.54 21.82c.56.1.76-.24.76-.54v-2.1c-3.1.67-3.76-1.31-3.76-1.31-.51-1.3-1.24-1.65-1.24-1.65-1.02-.7.08-.69.08-.69 1.13.08 1.73 1.16 1.73 1.16 1 1.72 2.62 1.23 3.26.94.1-.73.39-1.23.71-1.51-2.48-.28-5.09-1.24-5.09-5.53 0-1.22.44-2.21 1.16-2.99-.12-.28-.5-1.42.11-2.95 0 0 .95-.3 3.08 1.14a10.7 10.7 0 0 1 5.6 0c2.14-1.45 3.08-1.14 3.08-1.14.61 1.53.23 2.67.11 2.95.72.78 1.16 1.77 1.16 2.99 0 4.3-2.62 5.25-5.11 5.52.4.35.76 1.03.76 2.08v3.09c0 .3.2.65.77.54A11.2 11.2 0 0 0 12 .8Z" />
          </svg>
          <span>GitHub</span>
        </a>
      </nav>
    </footer>
  </div>
`;

const byId = <T extends HTMLElement>(id: string): T => {
  const element = document.getElementById(id);
  if (!element) throw new Error(`Required page element not found: ${id}`);
  return element as T;
};

const homeScreen = byId<HTMLElement>("home-screen");
const roomScreen = byId<HTMLElement>("room-screen");
const startButton = byId<HTMLButtonElement>("start-button");
const onlineCount = byId<HTMLElement>("online-count");
const onlineCountLabel = byId<HTMLElement>("online-count-label");
const authStatus = byId<HTMLElement>("auth-status");
const setupNotice = byId<HTMLElement>("setup-notice");
const roomState = byId<HTMLElement>("room-state");
const roomDetail = byId<HTMLElement>("room-detail");
const roomStateDot = byId<HTMLElement>("room-state-dot");
const roomNotice = byId<HTMLElement>("room-notice");
const pttButton = byId<HTMLButtonElement>("ptt-button");
const pttLabel = byId<HTMLElement>("ptt-label");
const leaveButton = byId<HTMLButtonElement>("leave-button");
const blockButton = byId<HTMLButtonElement>("block-button");
const reportButton = byId<HTMLButtonElement>("report-button");
const roomActions = byId<HTMLElement>("room-actions");
const reportForm = byId<HTMLFormElement>("report-form");
const reportReason = byId<HTMLSelectElement>("report-reason");
const reportDetails = byId<HTMLTextAreaElement>("report-details");
const reportCancel = byId<HTMLButtonElement>("report-cancel");
const reportSubmit = byId<HTMLButtonElement>("report-submit");
const remoteAudio = byId<HTMLAudioElement>("remote-audio");
const enableAudio = byId<HTMLButtonElement>("enable-audio");
const themeToggle = byId<HTMLButtonElement>("theme-toggle");
const installButton = byId<HTMLButtonElement>("install-button");
const headerSessionStatus = byId<HTMLElement>("header-session-status");
const headerSessionDot = byId<HTMLElement>("header-session-dot");
const headerSessionState = byId<HTMLElement>("header-session-state");
const headerOnlineCount = byId<HTMLElement>("header-online-count");
const captionToggle = byId<HTMLButtonElement>("caption-toggle");
const captionNote = byId<HTMLElement>("caption-note");
const captionTranscript = byId<HTMLElement>("caption-transcript");
const localCaption = byId<HTMLElement>("local-caption");
const remoteCaption = byId<HTMLElement>("remote-caption");

let user: User | undefined;
let api: WorkerApi | undefined;
let voice: VoiceRoom | undefined;
let localStream: MediaStream | undefined;
let roomId: string | undefined;
let presenceTimer = 0;
let busy = false;
const VOICE_MATCHING_ENABLED = true;
let currentVoiceState: VoiceState = "waiting";
let localCaptionConsent = false;
let remoteCaptionConsent = false;
let captionRecognition: OnDeviceCaptionRecognition | undefined;
let captionRecognitionStarting = false;
let captionRecognitionGeneration = 0;
let captionRestartTimer = 0;
let captionSupportChecking = false;
let roomGeneration = 0;
let captionStatusOverride = "";
let reportableRoom = false;
let deferredInstallPrompt: BeforeInstallPromptEvent | undefined;
let activeTheme: "light" | "dark" = (() => {
  const saved = localStorage.getItem("strangertalk-theme");
  if (saved === "light" || saved === "dark") return saved;
  return window.matchMedia("(prefers-color-scheme: light)").matches ? "light" : "dark";
})();

function applyTheme(theme: "light" | "dark"): void {
  activeTheme = theme;
  document.documentElement.dataset.theme = theme;
  localStorage.setItem("strangertalk-theme", theme);
  themeToggle.setAttribute(
    "aria-label",
    theme === "dark" ? "Switch to light theme" : "Switch to dark theme",
  );
  themeToggle.setAttribute("aria-pressed", String(theme === "light"));
}

applyTheme(activeTheme);
themeToggle.addEventListener("click", () => {
  applyTheme(activeTheme === "dark" ? "light" : "dark");
});

function setHeaderSessionStatus(message: string, state: string): void {
  headerSessionState.textContent = message;
  headerSessionDot.dataset.state = state;
}

function stopCaptionRecognition(): void {
  captionRecognitionGeneration += 1;
  window.clearTimeout(captionRestartTimer);
  captionRestartTimer = 0;
  captionRecognitionStarting = false;
  const recognition = captionRecognition;
  captionRecognition = undefined;
  recognition?.stop();
}

function updateCaptionControls(): void {
  const bothConsented = localCaptionConsent && remoteCaptionConsent;
  captionToggle.disabled = captionSupportChecking;
  captionToggle.setAttribute("aria-pressed", String(localCaptionConsent));
  captionToggle.textContent = localCaptionConsent
    ? "Turn captions off"
    : remoteCaptionConsent
      ? "Agree to captions"
      : "Enable on-device captions";
  captionNote.textContent = captionStatusOverride || (bothConsented
    ? "Both people agreed. Speech recognition stays on this device; captions are not saved."
    : remoteCaptionConsent
      ? "The stranger agreed. Enable captions to consent too; they stay off until you do."
      : localCaptionConsent
        ? "Waiting for the stranger to agree. Captions stay off until both people opt in."
        : "Optional. Both people must agree. On-device only; unsupported devices won't transcribe.");
  captionTranscript.hidden = !bothConsented;
  if (!bothConsented) {
    localCaption.textContent = "";
    remoteCaption.textContent = "";
    stopCaptionRecognition();
    return;
  }
  void updateCaptionRecognition();
}

async function updateCaptionRecognition(): Promise<void> {
  if (!localCaptionConsent || !remoteCaptionConsent || currentVoiceState !== "transmitting") {
    stopCaptionRecognition();
    return;
  }
  if (captionRecognition || captionRecognitionStarting) return;

  captionRecognitionStarting = true;
  const generation = ++captionRecognitionGeneration;
  try {
    const recognition = await createOnDeviceCaptionRecognition(navigator.language);
    captionRecognitionStarting = false;
    if (
      generation !== captionRecognitionGeneration ||
      !localCaptionConsent ||
      !remoteCaptionConsent ||
      currentVoiceState !== "transmitting"
    ) {
      recognition?.stop();
      return;
    }
    if (!recognition) {
      localCaptionConsent = false;
      captionStatusOverride = "On-device captions aren't available in this browser or language.";
      voice?.setCaptionConsent(false);
      updateCaptionControls();
      return;
    }

    captionRecognition = recognition;
    recognition.onresult = (event) => {
      for (let index = event.resultIndex; index < event.results.length; index += 1) {
        const result = event.results[index];
        const text = result[0]?.transcript.trim();
        if (!text) continue;
        localCaption.textContent = text;
        voice?.sendCaption(text, result.isFinal);
      }
    };
    recognition.onerror = () => {
      captionStatusOverride = "On-device captions stopped. Voice chat can continue normally.";
      captionNote.textContent = captionStatusOverride;
      stopCaptionRecognition();
    };
    recognition.onend = () => {
      if (captionRecognition !== recognition) return;
      captionRecognition = undefined;
      if (localCaptionConsent && remoteCaptionConsent && currentVoiceState === "transmitting") {
        captionRestartTimer = window.setTimeout(() => void updateCaptionRecognition(), 250);
      }
    };
    recognition.start();
  } catch {
    captionRecognitionStarting = false;
    captionStatusOverride = "On-device captions could not start. Voice chat can continue normally.";
    captionNote.textContent = captionStatusOverride;
    stopCaptionRecognition();
  }
}

captionToggle.addEventListener("click", async () => {
  if (localCaptionConsent) {
    localCaptionConsent = false;
    captionStatusOverride = "";
    voice?.setCaptionConsent(false);
    updateCaptionControls();
    return;
  }
  if (captionSupportChecking) return;
  captionSupportChecking = true;
  const generation = roomGeneration;
  updateCaptionControls();
  try {
    const available = await hasOnDeviceCaptionRecognition(navigator.language);
    if (generation !== roomGeneration) return;
    if (!available) {
      captionStatusOverride = "On-device captions aren't available in this browser or language.";
      updateCaptionControls();
      return;
    }
    captionStatusOverride = "";
    localCaptionConsent = true;
    voice?.setCaptionConsent(true);
    updateCaptionControls();
  } catch {
    if (generation === roomGeneration) {
      captionStatusOverride = "On-device caption support couldn't be checked.";
      updateCaptionControls();
    }
  } finally {
    if (generation === roomGeneration) {
      captionSupportChecking = false;
      updateCaptionControls();
    }
  }
});

function setNotice(element: HTMLElement, message: string, error = false): void {
  element.textContent = message;
  element.hidden = message.length === 0;
  element.classList.toggle("notice-error", error);
  element.classList.toggle("notice-success", !error && message.length > 0);
}

function renderOnlineCount(count: number | null): void {
  onlineCount.textContent = count === null ? "Unavailable" : String(count);
  onlineCountLabel.textContent = count === null ? "" : count === 1 ? "person online" : "people online";
  headerOnlineCount.textContent = count === null
    ? "Online unavailable"
    : `${count} ${count === 1 ? "person" : "people"} online`;
}

function updateStartButton(): void {
  const offline = !navigator.onLine;
  startButton.disabled = !VOICE_MATCHING_ENABLED || busy || !user || offline;
  startButton.textContent = VOICE_MATCHING_ENABLED
    ? offline ? "Offline — voice unavailable" : busy ? "Connecting…" : "Start talking →"
    : "Voice not available yet";
  byId<HTMLElement>("voice-unavailable-note").textContent = offline
    ? "Live matching and voice chat require an internet connection. No voice conversation works offline."
    : "Don't share personal information. Leave, block, or report at any time.";
}

function showHome(): void {
  roomGeneration += 1;
  captionSupportChecking = false;
  stopCaptionRecognition();
  localCaptionConsent = false;
  remoteCaptionConsent = false;
  localCaption.textContent = "";
  remoteCaption.textContent = "";
  captionTranscript.hidden = true;
  captionStatusOverride = "";
  currentVoiceState = "waiting";
  reportableRoom = false;
  document.body.classList.remove("in-room");
  headerSessionStatus.hidden = true;
  roomScreen.hidden = true;
  homeScreen.hidden = false;
  updateStartButton();
}

function showRoom(): void {
  roomGeneration += 1;
  captionSupportChecking = false;
  document.body.classList.add("in-room");
  headerSessionStatus.hidden = false;
  setHeaderSessionStatus("Finding a stranger", "waiting");
  localCaptionConsent = false;
  remoteCaptionConsent = false;
  localCaption.textContent = "";
  remoteCaption.textContent = "";
  captionTranscript.hidden = true;
  captionStatusOverride = "";
  updateCaptionControls();
  homeScreen.hidden = true;
  roomScreen.hidden = false;
  setNotice(roomNotice, "");
  roomState.textContent = "Finding a stranger";
  roomDetail.textContent = "Hang tight. You can leave at any time.";
  roomStateDot.dataset.state = "waiting";
  reportableRoom = false;
  blockButton.hidden = true;
  reportButton.hidden = true;
  roomActions.hidden = true;
  reportForm.hidden = true;
  pttButton.disabled = true;
  pttButton.setAttribute("aria-pressed", "false");
  pttLabel.textContent = "CONNECTING";
  blockButton.disabled = false;
}

function updateVoiceState(state: VoiceState): void {
  const presentation: Record<VoiceState, { title: string; detail: string }> = {
    waiting: {
      title: "Finding a stranger",
      detail: "Hang tight. You can leave at any time.",
    },
    connecting: {
      title: "Connecting",
      detail: "Setting up voice. Your microphone is muted until you hold the button.",
    },
    "requesting-turn": {
      title: "Requesting your turn",
      detail: "Keep holding to speak when your turn is granted.",
    },
    listening: {
      title: "Listening",
      detail: "Press and hold to talk. Release to listen.",
    },
    transmitting: {
      title: "You're talking",
      detail: "Release the button to stop transmitting.",
    },
    "remote-speaking": {
      title: "The other person is speaking",
      detail: "Wait for your turn, or leave whenever you want.",
    },
    reconnecting: {
      title: "Reconnecting",
      detail: "Your microphone is muted while the connection recovers.",
    },
    failed: {
      title: "Connection failed",
      detail: "Your microphone is muted. Leave and start a new conversation to retry.",
    },
    ended: {
      title: "Conversation ended",
      detail: "Your microphone is off. Leave the room when you're ready.",
    },
  };
  currentVoiceState = state;
  const view = presentation[state];
  setHeaderSessionStatus(
    state === "remote-speaking" ? "Stranger is talking" : view.title,
    state,
  );
  roomState.textContent = view.title;
  roomDetail.textContent = view.detail;
  roomStateDot.dataset.state = state;
  pttLabel.textContent = state === "transmitting"
    ? "TALKING"
    : state === "requesting-turn"
      ? "WAITING FOR TURN"
      : "HOLD TO TALK";
  pttButton.disabled = state !== "listening" && state !== "requesting-turn" && state !== "transmitting";
  pttButton.setAttribute(
    "aria-pressed",
    String(state === "transmitting" || state === "requesting-turn"),
  );
  void updateCaptionRecognition();
}

function updateRoomSnapshot(snapshot: RoomSnapshot): void {
  reportableRoom = snapshot.status === "active" &&
    snapshot.participantCount >= 2 &&
    typeof snapshot.peerUid === "string" &&
    snapshot.peerUid.length > 0;
  blockButton.hidden = !reportableRoom;
  reportButton.hidden = !reportableRoom;
  roomActions.hidden = !reportableRoom;
  if (!reportableRoom) reportForm.hidden = true;
  if (snapshot.status === "pending") {
    roomDetail.textContent = "Hang tight. You can leave at any time.";
    setHeaderSessionStatus("Finding a stranger", "waiting");
  } else if (snapshot.status === "active" && snapshot.participantCount < 2) {
    roomDetail.textContent = "Waiting for another participant.";
    setHeaderSessionStatus("Waiting for stranger", "waiting");
  }
}

async function refreshOnlineCount(): Promise<void> {
  if (!api) {
    renderOnlineCount(null);
    return;
  }
  try {
    const response = await api.request("/v1/stats");
    const count = response.onlineCount;
    if (typeof count !== "number" || !Number.isInteger(count) || count < 0) {
      throw new Error("The Worker returned an invalid online count.");
    }
    renderOnlineCount(count);
  } catch {
    renderOnlineCount(null);
  }
}

async function refreshPresence(): Promise<void> {
  if (!api || document.hidden) return;
  try {
    await api.request("/v1/presence", "POST");
    await refreshOnlineCount();
  } catch (error) {
    renderOnlineCount(null);
    authStatus.textContent = `Presence unavailable: ${messageOf(error)}`;
  }
}

async function initializeSession(): Promise<void> {
  if (missingFirebaseSettings.length > 0) {
    const variableNames: Record<string, string> = {
      VITE_FIREBASE_API_KEY: "FIREBASE_WEB_API_KEY",
      VITE_FIREBASE_PROJECT_ID: "FIREBASE_PROJECT_ID",
      VITE_FIREBASE_APP_ID: "FIREBASE_WEB_APP_ID",
    };
    const missingVariables = missingFirebaseSettings.map((name) => variableNames[name] ?? name);
    setupNotice.textContent = `Firebase setup is incomplete. Configure these repository variables: ${missingVariables.join(", ")}.`;
    setupNotice.hidden = false;
    authStatus.textContent = "Firebase configuration is required for online status.";
    renderOnlineCount(null);
    return;
  }

  try {
    const auth = createBrowserAuth();
    if (!auth) throw new Error("Firebase configuration is incomplete.");
    await auth.authStateReady();
    user = auth.currentUser ?? (await signInAnonymously(auth)).user;
    api = new WorkerApi(workerApiUrl, () => {
      if (!user) throw new Error("The anonymous session is unavailable.");
      return user.getIdToken();
    });
    authStatus.textContent = "Anonymous session ready";
    updateStartButton();
    await refreshPresence();
    presenceTimer = window.setInterval(() => void refreshPresence(), 20_000);
  } catch (error) {
    authStatus.textContent = `Sign-in unavailable: ${messageOf(error)}`;
    setupNotice.textContent =
      "Check that Anonymous Authentication is enabled and this site is in Firebase's authorized domains.";
    setupNotice.hidden = false;
    renderOnlineCount(null);
  }
}

async function startConversation(): Promise<void> {
  if (!VOICE_MATCHING_ENABLED) {
    setNotice(
      setupNotice,
      "Public voice matching is disabled until invite-only or moderated access and safeguarding controls are ready.",
    );
    return;
  }
  if (busy || !api || !user) return;
  busy = true;
  updateStartButton();
  setNotice(setupNotice, "");

  try {
    if (!navigator.mediaDevices?.getUserMedia) {
      throw new Error("Microphone access requires a supported browser on a secure HTTPS page.");
    }
    try {
      localStream = await navigator.mediaDevices.getUserMedia({
        audio: { echoCancellation: true, noiseSuppression: true, autoGainControl: true },
      });
    } catch (error) {
      throw new Error(microphoneErrorMessage(error));
    }
    localStream.getAudioTracks().forEach((track) => { track.enabled = false; });
    const session = await api.request("/v1/rooms/match", "POST");
    if (typeof session.roomId !== "string" || !/^[A-Za-z0-9_-]{4,64}$/.test(session.roomId)) {
      throw new Error("The Worker returned an invalid room identifier.");
    }
    roomId = session.roomId;
    showRoom();
    voice = new VoiceRoom(api, roomId, user.uid, localStream, {
      onState: updateVoiceState,
      onSnapshot: updateRoomSnapshot,
      onCaptionConsent: (enabled) => {
        remoteCaptionConsent = enabled;
        updateCaptionControls();
      },
      onCaption: (text) => { remoteCaption.textContent = text; },
      onRemoteStream: (stream) => {
        remoteAudio.srcObject = stream;
        void remoteAudio.play().then(
          () => { enableAudio.hidden = true; },
          () => { enableAudio.hidden = false; },
        );
      },
      onError: (message) => setNotice(roomNotice, message, true),
      onRoomClosed: () => {
        reportableRoom = false;
        blockButton.hidden = true;
        reportButton.hidden = true;
        roomActions.hidden = true;
        reportForm.hidden = true;
        setHeaderSessionStatus("Stranger left", "ended");
        setNotice(roomNotice, "The other person left. You can leave the room.", false);
      },
    });
    voice.start();
  } catch (error) {
    localStream?.getTracks().forEach((track) => track.stop());
    localStream = undefined;
    setNotice(setupNotice, messageOf(error), true);
    showHome();
  } finally {
    busy = false;
    updateStartButton();
  }
}

async function leaveConversation(): Promise<void> {
  const endingRoomId = roomId;
  let leaveError: unknown;
  try {
    if (api && endingRoomId) {
      await api.request(`/v1/rooms/${encodeURIComponent(endingRoomId)}/leave`, "POST");
    }
  } catch (error) {
    leaveError = error;
  } finally {
    voice?.stop();
    voice = undefined;
    localStream?.getTracks().forEach((track) => track.stop());
    localStream = undefined;
    roomId = undefined;
    remoteAudio.srcObject = null;
    enableAudio.hidden = true;
    reportForm.hidden = true;
    showHome();
  }
  if (leaveError) setNotice(setupNotice, `Left locally, but the Worker could not confirm: ${messageOf(leaveError)}`, true);
}

async function blockParticipant(): Promise<void> {
  if (!api || !roomId || !reportableRoom) return;
  blockButton.disabled = true;
  try {
    await api.request(`/v1/rooms/${encodeURIComponent(roomId)}/block`, "POST");
    setNotice(roomNotice, "Participant blocked. Your microphone is off.", false);
    blockButton.disabled = true;
    reportableRoom = false;
    blockButton.hidden = true;
    reportButton.hidden = true;
    roomActions.hidden = true;
    reportForm.hidden = true;
    voice?.stop();
    localStream?.getTracks().forEach((track) => track.stop());
    localStream = undefined;
    updateVoiceState("ended");
  } catch (error) {
    blockButton.disabled = false;
    setNotice(roomNotice, messageOf(error), true);
  }
}

async function submitReport(event: SubmitEvent): Promise<void> {
  event.preventDefault();
  if (!api || !roomId || !reportableRoom) return;
  reportSubmit.disabled = true;
  try {
    await api.request(`/v1/rooms/${encodeURIComponent(roomId)}/report`, "POST", {
      reasonCode: reportReason.value,
      details: reportDetails.value.trim().slice(0, 300),
    });
    reportForm.hidden = true;
    reportDetails.value = "";
    setNotice(roomNotice, "Report sent. Thank you for letting us know.", false);
  } catch (error) {
    setNotice(roomNotice, messageOf(error), true);
  } finally {
    reportSubmit.disabled = false;
  }
}

function messageOf(error: unknown): string {
  return error instanceof Error ? error.message : "An unexpected error occurred.";
}

function microphoneErrorMessage(error: unknown): string {
  if (error instanceof DOMException) {
    if (error.name === "NotFoundError" || error.name === "DevicesNotFoundError") {
      return "No microphone was found. Connect or enable a microphone in your device settings, then try again.";
    }
    if (error.name === "NotAllowedError" || error.name === "PermissionDeniedError") {
      return "Microphone access is blocked. Allow microphone access for this site in your browser settings, then try again.";
    }
    if (error.name === "NotReadableError" || error.name === "TrackStartError") {
      return "Your microphone is unavailable or in use by another app. Close other apps using it, then try again.";
    }
  }
  return messageOf(error);
}

startButton.addEventListener("click", () => void startConversation());
leaveButton.addEventListener("click", () => void leaveConversation());
blockButton.addEventListener("click", () => void blockParticipant());
reportButton.addEventListener("click", () => {
  if (!reportableRoom) return;
  reportForm.hidden = !reportForm.hidden;
});
reportCancel.addEventListener("click", () => { reportForm.hidden = true; });
reportForm.addEventListener("submit", (event) => void submitReport(event));
enableAudio.addEventListener("click", () => {
  void remoteAudio.play().then(
    () => { enableAudio.hidden = true; },
    (error: unknown) => setNotice(roomNotice, messageOf(error), true),
  );
});

function releaseTalk(): void {
  voice?.setHeld(false);
}

pttButton.addEventListener("pointerdown", (event) => {
  event.preventDefault();
  pttButton.setPointerCapture(event.pointerId);
  voice?.setHeld(true);
});
pttButton.addEventListener("pointerup", releaseTalk);
pttButton.addEventListener("pointercancel", releaseTalk);
pttButton.addEventListener("lostpointercapture", releaseTalk);
pttButton.addEventListener("keydown", (event) => {
  if ((event.code === "Space" || event.code === "Enter") && !event.repeat) {
    event.preventDefault();
    voice?.setHeld(true);
  }
});
pttButton.addEventListener("keyup", (event) => {
  if (event.code === "Space" || event.code === "Enter") {
    event.preventDefault();
    releaseTalk();
  }
});
pttButton.addEventListener("blur", releaseTalk);

document.addEventListener("visibilitychange", () => {
  voice?.setLifecycleActive(!document.hidden);
  if (document.hidden) {
    releaseTalk();
  } else {
    void refreshPresence();
  }
});
window.addEventListener("pagehide", () => {
  releaseTalk();
  voice?.stop();
  window.clearInterval(presenceTimer);
  if (api && user) {
    void user.getIdToken()
      .then((token) => fetch(new URL("/v1/presence", workerApiUrl), {
        method: "DELETE",
        keepalive: true,
        headers: { Authorization: `Bearer ${token}` },
      }))
      .catch(() => { renderOnlineCount(null); });
  }
});

void initializeSession();

window.addEventListener("offline", updateStartButton);
window.addEventListener("online", updateStartButton);

installButton.addEventListener("click", async () => {
  if (!deferredInstallPrompt) return;
  const prompt = deferredInstallPrompt;
  deferredInstallPrompt = undefined;
  installButton.hidden = true;
  await prompt.prompt();
});

window.addEventListener("beforeinstallprompt", (event: Event) => {
  event.preventDefault();
  deferredInstallPrompt = event as BeforeInstallPromptEvent;
  installButton.hidden = false;
});

window.addEventListener("appinstalled", () => {
  deferredInstallPrompt = undefined;
  installButton.hidden = true;
});

if (import.meta.env.PROD && "serviceWorker" in navigator) {
  window.addEventListener("load", () => {
    const basePath = import.meta.env.BASE_URL;
    void navigator.serviceWorker.register(
      new URL(`${basePath}sw.js`, window.location.origin),
      { scope: basePath },
    ).catch(() => {
      // The online app remains usable when service workers are unavailable.
    });
  });
}

interface BeforeInstallPromptEvent extends Event {
  prompt(): Promise<void>;
}
