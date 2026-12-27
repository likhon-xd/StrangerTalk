const STORAGE_KEY = "strangertalk.pendingReviews.v1";
const ROOM_ID_PATTERN = /^[A-Za-z0-9_-]{4,64}$/;

type ReviewStorage = Pick<Storage, "getItem" | "setItem">;

function browserStorage(): ReviewStorage | undefined {
  try {
    return window.localStorage;
  } catch {
    return undefined;
  }
}

function readJson(storage: ReviewStorage | undefined): unknown {
  if (!storage) return [];
  try {
    const raw = storage.getItem(STORAGE_KEY);
    return raw ? (JSON.parse(raw) as unknown) : [];
  } catch {
    return [];
  }
}

export function sanitizePendingReviewIds(value: unknown): string[] {
  if (!Array.isArray(value)) return [];
  return [...new Set(
    value.filter(
      (item): item is string => typeof item === "string" && ROOM_ID_PATTERN.test(item),
    ),
  )];
}

export function loadPendingReviewIds(storage: ReviewStorage | undefined = browserStorage()): string[] {
  return sanitizePendingReviewIds(readJson(storage));
}

export function savePendingReviewIds(
  roomIds: string[],
  storage: ReviewStorage | undefined = browserStorage(),
): void {
  if (!storage) return;
  try {
    storage.setItem(STORAGE_KEY, JSON.stringify(sanitizePendingReviewIds(roomIds)));
  } catch {
    // Private browsing or quota limits must not break the call UI.
  }
}

export function addPendingReviewId(roomIds: string[], roomId: string): string[] {
  if (!ROOM_ID_PATTERN.test(roomId)) return sanitizePendingReviewIds(roomIds);
  return sanitizePendingReviewIds([...roomIds, roomId]);
}

export function removePendingReviewId(roomIds: string[], roomId: string): string[] {
  return sanitizePendingReviewIds(roomIds).filter((id) => id !== roomId);
}

export function validateRating(value: unknown): number | null {
  const rating = Number(value);
  return Number.isInteger(rating) && rating >= 1 && rating <= 5 ? rating : null;
}

export function friendlyErrorMessage(error: unknown): string {
  if (error && typeof error === "object") {
    const candidate = error as { code?: unknown; message?: unknown; status?: unknown };
    const code = typeof candidate.code === "string" ? candidate.code : "";
    const message = typeof candidate.message === "string" ? candidate.message : "";
    if (code === "resource-exhausted") {
      return "Too many attempts right now. Please wait a moment and try again.";
    }
    if (code === "unauthenticated") {
      return "Couldn't verify your session. Reload the page and try again.";
    }
    if (code === "permission-denied") {
      return message || "This conversation isn't available anymore.";
    }
    if (code === "failed-precondition") {
      return message || "This action isn't available right now.";
    }
    if (code === "not-found") return "This room is no longer available.";
    if (code === "invalid-argument") {
      return message || "Please check the form and try again.";
    }
    if (message) return message;
    if (typeof candidate.status === "number" && candidate.status > 0) {
      return `Request failed (HTTP ${candidate.status}). Please try again.`;
    }
  }
  if (error instanceof Error && error.message) return error.message;
  return "An unexpected error occurred.";
}
