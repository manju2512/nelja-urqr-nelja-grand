import { getAuthToken } from "./apiClient";

/**
 * URQR Real-Time Event Client:
 * - Production / Docker: Connects to Centrifugo (Go) WebSocket when NEXT_PUBLIC_CENTRIFUGO_URL is configured,
 *   with automatic fail-over to authenticated Spring Boot Server-Sent Events (/api/v1/realtime/stream?token=...)
 *   if Centrifugo rejects subscriptions or fails repeatedly.
 * - Zero-Docker Local Dev: Connects directly to authenticated Spring Boot SSE (/api/v1/realtime/stream?token=...).
 * Pushes instant updates to Customer, Kitchen (KDS), Waiter Mobile/Tablet, and Manager without screen refreshes.
 */
export interface RealtimeEventMessage {
  eventId?: string;
  type: string;
  tableNumber?: string | null;
  seatNumber?: number | null;
  payload?: Record<string, unknown>;
  timestamp?: string;
}

type EventHandler = (event: RealtimeEventMessage) => void;

const API_BASE = (process.env.NEXT_PUBLIC_API_URL || "http://localhost:8080").replace(/\/$/, "");
const CENTRIFUGO_URL = (process.env.NEXT_PUBLIC_CENTRIFUGO_URL || "").trim();
const MAX_SEEN_EVENT_IDS = 300;

class UrqrRealtimeClient {
  private sse: EventSource | null = null;
  private sseToken: string | null = null;
  private ws: WebSocket | null = null;
  private handlers = new Map<string, Set<EventHandler>>();
  private reconnectTimer: ReturnType<typeof setTimeout> | null = null;
  private reconnectDelay = 1000;
  private cmdId = 1;
  private listenersBound = false;
  private centrifugoFailures = 0;
  private forceSseFallback = false;
  private seenEventIds: string[] = [];
  private seenEventSet = new Set<string>();

  private bindGlobalListeners() {
    if (this.listenersBound || typeof window === "undefined") return;
    this.listenersBound = true;
    window.addEventListener("online", () => {
      this.reconnectDelay = 1000;
      this.centrifugoFailures = 0;
      if (this.handlers.size > 0) {
        this.ensureConnected();
      }
    });
    window.addEventListener("urqrAuthUpdated", () => {
      const nextToken = getAuthToken();
      if (this.sse && this.sseToken !== nextToken) {
        this.sse.close();
        this.sse = null;
        this.sseToken = null;
      }
      if (this.handlers.size > 0 && nextToken) {
        this.reconnectDelay = 1000;
        this.ensureConnected();
      }
    });
  }

  subscribe(channel: string, handler: EventHandler): () => void {
    this.bindGlobalListeners();
    if (!this.handlers.has(channel)) {
      this.handlers.set(channel, new Set());
    }
    this.handlers.get(channel)!.add(handler);
    this.ensureConnected();

    return () => {
      const set = this.handlers.get(channel);
      if (set) {
        set.delete(handler);
        if (set.size === 0) this.handlers.delete(channel);
      }
      if (this.handlers.size === 0) {
        this.disconnect();
      }
    };
  }

  private isDuplicateEvent(event: RealtimeEventMessage): boolean {
    const id = event?.eventId;
    if (!id) return false;
    if (this.seenEventSet.has(id)) return true;
    this.seenEventSet.add(id);
    this.seenEventIds.push(id);
    if (this.seenEventIds.length > MAX_SEEN_EVENT_IDS) {
      const oldest = this.seenEventIds.shift();
      if (oldest) this.seenEventSet.delete(oldest);
    }
    return false;
  }

  private dispatch(event: RealtimeEventMessage) {
    if (!event || !event.type) return;
    if (this.isDuplicateEvent(event)) return;
    this.handlers.forEach((set) => {
      set.forEach((fn) => {
        try {
          fn(event);
        } catch {}
      });
    });
  }

  private ensureConnected() {
    if (typeof window === "undefined") return;
    if (CENTRIFUGO_URL && !this.forceSseFallback) {
      this.connectCentrifugo();
    } else {
      this.connectSse();
    }
  }

  private connectSse() {
    const token = getAuthToken();
    if (!token) {
      // Wait for QR session verify or staff PIN login (urqrAuthUpdated will trigger connect)
      return;
    }
    if (this.sse && this.sse.readyState !== EventSource.CLOSED && this.sseToken === token) return;
    if (this.sse) {
      this.sse.close();
      this.sse = null;
    }
    try {
      const es = new EventSource(`${API_BASE}/api/v1/realtime/stream?token=${encodeURIComponent(token)}`);
      this.sse = es;
      this.sseToken = token;
      const handlePayload = (rawData: unknown) => {
        try {
          const parsed: RealtimeEventMessage = JSON.parse(String(rawData));
          this.dispatch(parsed);
        } catch {}
      };
      es.addEventListener("state_event", (msg: MessageEvent) => handlePayload(msg.data));
      es.onmessage = (msg: MessageEvent) => handlePayload(msg.data);
      es.onopen = () => {
        this.reconnectDelay = 1000;
      };
      es.onerror = () => {
        es.close();
        if (this.sse === es) {
          this.sse = null;
          this.sseToken = null;
        }
        this.scheduleReconnect();
      };
    } catch {
      this.scheduleReconnect();
    }
  }

  private connectCentrifugo() {
    if (this.ws && (this.ws.readyState === WebSocket.OPEN || this.ws.readyState === WebSocket.CONNECTING)) return;
    try {
      const ws = new WebSocket(CENTRIFUGO_URL);
      this.ws = ws;
      let subscribed = false;

      const sendSubscriptions = () => {
        if (subscribed || ws.readyState !== WebSocket.OPEN) return;
        subscribed = true;
        const path = typeof window !== "undefined" ? (window.location.pathname || "/") : "/";
        const channels = path.startsWith("/manager")
          ? ["manager:all", "floor:all", "kitchen:all"]
          : path.startsWith("/kitchen")
          ? ["kitchen:all"]
          : path.startsWith("/waiter")
          ? ["floor:all", "kitchen:all"]
          : ["floor:all"];
        for (const ch of channels) {
          ws.send(JSON.stringify({ id: this.cmdId++, subscribe: { channel: ch } }));
        }
      };

      ws.onopen = () => {
        this.reconnectDelay = 1000;
        ws.send(JSON.stringify({ id: this.cmdId++, connect: {} }));
      };

      ws.onmessage = (msg) => {
        const lines = String(msg.data).split("\n").filter(Boolean);
        for (const line of lines) {
          try {
            const frame = JSON.parse(line);
            if (Object.keys(frame).length === 0) {
              if (ws.readyState === WebSocket.OPEN) ws.send("{}");
              continue;
            }
            if (frame?.connect && !subscribed) {
              this.centrifugoFailures = 0;
              sendSubscriptions();
              continue;
            }
            if (frame?.error?.code === 103) {
              console.warn("[Realtime] Centrifugo permission denied (103); falling back to Spring Boot SSE.");
              this.forceSseFallback = true;
              ws.close();
              this.ws = null;
              this.connectSse();
              return;
            }
            const data = frame?.push?.pub?.data;
            if (data && data.type) {
              this.dispatch(data as RealtimeEventMessage);
            }
          } catch {}
        }
      };

      ws.onclose = () => {
        if (this.ws === ws) this.ws = null;
        if (this.forceSseFallback) return;
        this.centrifugoFailures += 1;
        if (this.centrifugoFailures >= 2) {
          this.forceSseFallback = true;
          this.connectSse();
          return;
        }
        this.scheduleReconnect();
      };

      ws.onerror = () => {
        try {
          ws.close();
        } catch {}
      };
    } catch {
      this.centrifugoFailures += 1;
      if (this.centrifugoFailures >= 2) {
        this.forceSseFallback = true;
        this.connectSse();
      } else {
        this.scheduleReconnect();
      }
    }
  }

  private scheduleReconnect() {
    if (this.handlers.size === 0) return;
    if (this.reconnectTimer) clearTimeout(this.reconnectTimer);
    const jitter = Math.floor(Math.random() * 400);
    this.reconnectTimer = setTimeout(() => {
      this.reconnectDelay = Math.min(this.reconnectDelay * 1.6, 10000);
      this.ensureConnected();
    }, this.reconnectDelay + jitter);
  }

  private disconnect() {
    if (this.reconnectTimer) {
      clearTimeout(this.reconnectTimer);
      this.reconnectTimer = null;
    }
    if (this.sse) {
      this.sse.close();
      this.sse = null;
      this.sseToken = null;
    }
    if (this.ws) {
      this.ws.onclose = null;
      this.ws.close();
      this.ws = null;
    }
  }
}

export const realtimeClient = new UrqrRealtimeClient();
