import { getApps, initializeApp } from "firebase/app";
import { getAuth, type Auth } from "firebase/auth";

const projectId = import.meta.env.VITE_FIREBASE_PROJECT_ID?.trim() ?? "";
const appId = import.meta.env.VITE_FIREBASE_APP_ID?.trim() ?? "";
const firebaseConfig = {
  apiKey: import.meta.env.VITE_FIREBASE_API_KEY?.trim() ?? "",
  authDomain:
    import.meta.env.VITE_FIREBASE_AUTH_DOMAIN?.trim() || `${projectId}.firebaseapp.com`,
  projectId,
  ...(appId ? { appId } : {}),
};

// Anonymous sign-in needs the project API key and project ID. A registered Web app
// (appId) and authDomain are optional for the Firebase JS SDK's anonymous provider.
export const missingFirebaseSettings = [
  ["VITE_FIREBASE_API_KEY", firebaseConfig.apiKey],
  ["VITE_FIREBASE_PROJECT_ID", firebaseConfig.projectId],
]
  .filter(([, value]) => value.trim().length === 0)
  .map(([name]) => name);

export function createBrowserAuth(): Auth | undefined {
  if (missingFirebaseSettings.length > 0) return undefined;
  const app = getApps().find((candidate) => candidate.name === "strangertalk-web")
    ?? initializeApp(firebaseConfig, "strangertalk-web");
  return getAuth(app);
}

export const workerApiUrl =
  import.meta.env.VITE_WORKER_API_URL || "https://strangertalk.likhonxdev.workers.dev";
