import { orderApi, pingApi, tableApi } from "../services/endpoints";

export type OutboxActionType = "FIRE_KOT" | "CALL_KITCHEN" | "SEAT_GUESTS" | "VACATE_TABLE";

export interface OutboxItem {
  id: string;
  idempotencyKey?: string;
  type: OutboxActionType;
  payload: any;
  createdAt: number;
  retryCount: number;
  lastError?: string;
}

export interface OutboxSnapshot {
  pending: number;
  failed: number;
  status: "SYNCED" | "SYNCING" | "OFFLINE";
}

const STORAGE_KEY = "thoogudeepa_waiter_outbox_v2";
const DEAD_LETTER_KEY = "thoogudeepa_waiter_outbox_dead_v2";
const MAX_RETRIES = 5;

class WaiterLocalOutbox {
  private queue: OutboxItem[] = [];
  private deadLetter: OutboxItem[] = [];
  private listeners = new Set<(state: OutboxSnapshot) => void>();
  private flushing = false;
  private retryTimer: ReturnType<typeof setTimeout> | null = null;

  constructor() {
    if (typeof window !== "undefined") {
      try {
        const raw = localStorage.getItem(STORAGE_KEY);
        if (raw) this.queue = JSON.parse(raw);
        const rawDead = localStorage.getItem(DEAD_LETTER_KEY);
        if (rawDead) this.deadLetter = JSON.parse(rawDead);
      } catch {
        this.queue = [];
        this.deadLetter = [];
      }
      window.addEventListener("online", () => void this.flushQueue());
      window.addEventListener("offline", () => this.emit());
    }
  }

  subscribe(fn: (state: OutboxSnapshot) => void): () => void {
    this.listeners.add(fn);
    this.emit();
    return () => this.listeners.delete(fn);
  }

  private emit() {
    const isOnline = typeof navigator === "undefined" ? true : navigator.onLine;
    const status = !isOnline ? "OFFLINE" : this.flushing ? "SYNCING" : "SYNCED";
    const snapshot: OutboxSnapshot = {
      pending: this.queue.length,
      failed: this.deadLetter.length,
      status,
    };
    this.listeners.forEach((fn) => fn(snapshot));
  }

  private saveQueue() {
    if (typeof window !== "undefined") {
      try {
        localStorage.setItem(STORAGE_KEY, JSON.stringify(this.queue));
        localStorage.setItem(DEAD_LETTER_KEY, JSON.stringify(this.deadLetter.slice(-25)));
      } catch {
        // Ignore storage quota errors in restricted browsers
      }
    }
    this.emit();
  }

  enqueue(item: Omit<OutboxItem, "id" | "createdAt" | "retryCount">): string {
    const key = item.idempotencyKey || item.payload?.idempotencyKey;
    if (key) {
      const existing = this.queue.find((q) => q.idempotencyKey === key || q.payload?.idempotencyKey === key);
      if (existing) return existing.id;
    }
    const id = typeof crypto !== "undefined" && "randomUUID" in crypto
      ? `ob-${crypto.randomUUID()}`
      : `ob-${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
    this.queue.push({ ...item, id, idempotencyKey: key || id, createdAt: Date.now(), retryCount: 0 });
    this.saveQueue();
    if (typeof navigator !== "undefined" && navigator.onLine) {
      void this.flushQueue();
    }
    return id;
  }

  retryDeadLetter(): void {
    if (this.deadLetter.length === 0) return;
    const revived = this.deadLetter.map((it) => ({ ...it, retryCount: 0, lastError: undefined }));
    this.deadLetter = [];
    this.queue.push(...revived);
    this.saveQueue();
    void this.flushQueue();
  }

  clearDeadLetter(): void {
    this.deadLetter = [];
    this.saveQueue();
  }

  getDeadLetterItems(): OutboxItem[] {
    return [...this.deadLetter];
  }

  async flushQueue(): Promise<void> {
    if (this.flushing || this.queue.length === 0) return;
    if (typeof navigator !== "undefined" && !navigator.onLine) {
      this.emit();
      return;
    }
    this.flushing = true;
    this.emit();

    const snapshot = [...this.queue];
    const succeededIds = new Set<string>();
    const deadLetterItems: OutboxItem[] = [];
    const droppedIds = new Set<string>();
    const retryUpdates = new Map<string, { count: number; error: string }>();

    try {
      for (const item of snapshot) {
        try {
          if (item.type === "FIRE_KOT") {
            await orderApi.create({ ...item.payload, idempotencyKey: item.idempotencyKey || item.payload?.idempotencyKey || item.id });
          } else if (item.type === "CALL_KITCHEN") {
            await pingApi.create(item.payload);
          } else if (item.type === "SEAT_GUESTS") {
            await tableApi.seat(item.payload);
          } else if (item.type === "VACATE_TABLE") {
            await tableApi.vacate(item.payload);
          }
          succeededIds.add(item.id);
        } catch (err: any) {
          const nextRetry = item.retryCount + 1;
          const errMsg = err?.message || "Sync failed";
          // Don't retry permanent 4xx validation/conflict errors forever
          const isPermanent4xx = err?.status && err.status >= 400 && err.status < 500 && err.status !== 408 && err.status !== 429;
          if (nextRetry > MAX_RETRIES || isPermanent4xx) {
            droppedIds.add(item.id);
            deadLetterItems.push({ ...item, retryCount: nextRetry, lastError: errMsg });
          } else {
            retryUpdates.set(item.id, { count: nextRetry, error: errMsg });
          }
        }
      }
    } finally {
      this.queue = this.queue
        .filter((it) => !succeededIds.has(it.id) && !droppedIds.has(it.id))
        .map((it) => {
          const upd = retryUpdates.get(it.id);
          return upd ? { ...it, retryCount: upd.count, lastError: upd.error } : it;
        });
      if (deadLetterItems.length > 0) {
        this.deadLetter = [...this.deadLetter, ...deadLetterItems].slice(-25);
        if (typeof window !== "undefined") {
          window.dispatchEvent(new CustomEvent("waiterOutboxDeadLetter", { detail: deadLetterItems }));
        }
      }
      this.flushing = false;
      this.saveQueue();

      if (this.queue.length > 0 && typeof navigator !== "undefined" && navigator.onLine) {
        if (this.retryTimer) clearTimeout(this.retryTimer);
        const maxAttempt = Math.max(...this.queue.map((q) => q.retryCount));
        const backoff = Math.min(30000, 2000 * Math.pow(2, maxAttempt)) + Math.floor(Math.random() * 600);
        this.retryTimer = setTimeout(() => void this.flushQueue(), backoff);
      }
    }
  }

  getPendingCount(): number {
    return this.queue.length;
  }
}

export const waiterLocalOutbox = new WaiterLocalOutbox();
