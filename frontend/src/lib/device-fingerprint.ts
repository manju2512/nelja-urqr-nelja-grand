import FingerprintJS from "@fingerprintjs/fingerprintjs";

const FP_STORAGE_KEY = "thoogudeepa_fp_visitor_id";
const FP_STATE_CACHE_KEY = "thoogudeepa_fp_session_state";

let cachedVisitorId: string | null = null;
let fpLoadPromise: Promise<string> | null = null;

export interface CachedFingerprintSession {
  visitorId: string;
  sessionId: string;
  tableNumber: string;
  seatNumber: number;
  updatedAt: number;
}

export async function resolveDeviceFingerprint(): Promise<string> {
  if (typeof window === "undefined") return "ssr-device";
  if (cachedVisitorId) return cachedVisitorId;

  try {
    const stored = localStorage.getItem(FP_STORAGE_KEY) || sessionStorage.getItem(FP_STORAGE_KEY);
    if (stored && stored.startsWith("fp-")) {
      cachedVisitorId = stored;
      return stored;
    }
  } catch {}

  if (!fpLoadPromise) {
    fpLoadPromise = FingerprintJS.load()
      .then((fp) => fp.get())
      .then((result) => {
        const id = `fp-${result.visitorId}`;
        cachedVisitorId = id;
        try {
          localStorage.setItem(FP_STORAGE_KEY, id);
          sessionStorage.setItem(FP_STORAGE_KEY, id);
        } catch {}
        return id;
      })
      .catch(() => {
        const fallback = `fp-fb-${typeof crypto !== "undefined" && "randomUUID" in crypto ? crypto.randomUUID() : Date.now()}`;
        cachedVisitorId = fallback;
        try {
          localStorage.setItem(FP_STORAGE_KEY, fallback);
          sessionStorage.setItem(FP_STORAGE_KEY, fallback);
        } catch {}
        return fallback;
      });
  }
  return fpLoadPromise;
}

export function getDeviceFingerprint(): string {
  if (typeof window === "undefined") return "ssr-device";
  if (cachedVisitorId) return cachedVisitorId;
  try {
    const stored = localStorage.getItem(FP_STORAGE_KEY) || sessionStorage.getItem(FP_STORAGE_KEY);
    if (stored) {
      cachedVisitorId = stored;
      return stored;
    }
  } catch {}
  void resolveDeviceFingerprint();
  const fallback = `fp-init-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
  cachedVisitorId = fallback;
  try {
    localStorage.setItem(FP_STORAGE_KEY, fallback);
    sessionStorage.setItem(FP_STORAGE_KEY, fallback);
  } catch {}
  return fallback;
}

export function cacheFingerprintSessionState(state: CachedFingerprintSession): void {
  if (typeof window === "undefined") return;
  try {
    localStorage.setItem(FP_STATE_CACHE_KEY, JSON.stringify(state));
    sessionStorage.setItem(FP_STATE_CACHE_KEY, JSON.stringify(state));
  } catch {}
}

export function getCachedFingerprintSessionState(): CachedFingerprintSession | null {
  if (typeof window === "undefined") return null;
  try {
    const raw = sessionStorage.getItem(FP_STATE_CACHE_KEY) || localStorage.getItem(FP_STATE_CACHE_KEY);
    return raw ? (JSON.parse(raw) as CachedFingerprintSession) : null;
  } catch {
    return null;
  }
}

export function clearCachedFingerprintSessionState(): void {
  if (typeof window === "undefined") return;
  try {
    localStorage.removeItem(FP_STATE_CACHE_KEY);
    sessionStorage.removeItem(FP_STATE_CACHE_KEY);
  } catch {}
}

export const getOrCreateDeviceToken = getDeviceFingerprint;
