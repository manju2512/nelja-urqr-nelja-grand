const API_BASE = (process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080").replace(/\/$/, "");

function getPortalTokenKey(): string {
  if (typeof window === "undefined") return "thoogudeepa_jwt_customer";
  const path = window.location.pathname || "/";
  if (path.startsWith("/manager") || path.startsWith("/qr-deck")) return "thoogudeepa_jwt_manager";
  if (path.startsWith("/kitchen")) return "thoogudeepa_jwt_kitchen";
  if (path.startsWith("/waiter")) return "thoogudeepa_jwt_waiter";
  return "thoogudeepa_jwt_customer";
}

export function getAuthToken(): string | null {
  if (typeof window === "undefined") return null;
  const key = getPortalTokenKey();
  try {
    return sessionStorage.getItem(key) || localStorage.getItem(key);
  } catch {
    return null;
  }
}

export function setAuthToken(token: string | null): void {
  if (typeof window === "undefined") return;
  const key = getPortalTokenKey();
  let previous: string | null = null;
  try {
    previous = sessionStorage.getItem(key) || localStorage.getItem(key);
    if (token) {
      sessionStorage.setItem(key, token);
      localStorage.setItem(key, token);
    } else {
      sessionStorage.removeItem(key);
      localStorage.removeItem(key);
    }
  } catch {
    // Ignore restricted private-mode storage errors
  }
  if (previous !== token) {
    window.dispatchEvent(new CustomEvent("urqrAuthUpdated", { detail: { hasToken: Boolean(token) } }));
  }
}

export function clearPortalAuthToken(): void {
  setAuthToken(null);
}

export class ApiError extends Error {
  status: number;
  code: string;
  data: any;
  constructor(status: number, code: string, message: string, data?: any) {
    super(message);
    this.status = status;
    this.code = code;
    this.data = data;
  }
}

function normalizeHeaders(input?: HeadersInit): Record<string, string> {
  if (!input) return {};
  if (input instanceof Headers) {
    const out: Record<string, string> = {};
    input.forEach((v, k) => {
      out[k] = v;
    });
    return out;
  }
  if (Array.isArray(input)) {
    const out: Record<string, string> = {};
    for (const [k, v] of input) {
      out[k] = v;
    }
    return out;
  }
  return { ...(input as Record<string, string>) };
}

export async function apiRequest<T>(path: string, options: RequestInit = {}): Promise<T> {
  const url = path.startsWith("http") ? path : `${API_BASE}${path}`;
  const token = getAuthToken();
  const callerHeaders = normalizeHeaders(options.headers);
  const headers: Record<string, string> = {
    ...callerHeaders,
    "Content-Type": callerHeaders["Content-Type"] || callerHeaders["content-type"] || "application/json",
    "X-Request-Id": typeof crypto !== "undefined" && "randomUUID" in crypto
      ? crypto.randomUUID()
      : `req-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`,
  };
  if (token && !headers["Authorization"]) {
    headers["Authorization"] = `Bearer ${token}`;
  }

  const controller = !options.signal ? new AbortController() : null;
  const timeoutId = controller ? setTimeout(() => controller.abort(), 15000) : null;
  try {
    const res = await fetch(url, {
      cache: "no-store",
      ...options,
      signal: options.signal ?? controller?.signal,
      headers,
    });
    const text = await res.text();
    let data: any = {};
    try {
      data = text ? JSON.parse(text) : {};
    } catch {
      data = { error: text };
    }

    if (!res.ok) {
      if (res.status === 401 && typeof window !== "undefined") {
        // Only clear stale token on protected endpoints (not login attempts)
        if (!path.includes("/auth/login")) {
          setAuthToken(null);
          window.dispatchEvent(new CustomEvent("urqrAuthExpired", { detail: { path } }));
        }
      }
      throw new ApiError(
        res.status,
        data?.code || `HTTP_${res.status}`,
        data?.error || data?.message || `Request failed with status ${res.status}`,
        data
      );
    }
    return data as T;
  } finally {
    if (timeoutId) clearTimeout(timeoutId);
  }
}
