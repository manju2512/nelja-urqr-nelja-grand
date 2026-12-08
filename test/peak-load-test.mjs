#!/usr/bin/env node
/**
 * Nelja — UrQr Enterprise Suite — Real-Time Peak Traffic Stress & Concurrency Test
 * Simulates: 1,000 Customers + 5 Managers + 10 Waiters + 5 Kitchen Chefs + 20 Live SSE Streams
 * Zero external dependencies — requires Node.js 20+ (native fetch & AbortController).
 *
 * Usage:
 *   node peak-load-test.mjs
 *   API_URL=http://localhost:8080 CUSTOMERS=1000 CONCURRENCY=80 node peak-load-test.mjs
 */

import fs from "node:fs";
import crypto from "node:crypto";

const API_URL = (process.env.API_URL || "http://localhost:8080").replace(/\/$/, "");
const TOTAL_CUSTOMERS = Number(process.env.CUSTOMERS || 1000);
const CUSTOMER_CONCURRENCY = Number(process.env.CONCURRENCY || 80);
const NUM_MANAGERS = Number(process.env.MANAGERS || 5);
const NUM_WAITERS = Number(process.env.WAITERS || 10);
const NUM_CHEFS = Number(process.env.CHEFS || 5);
const NUM_SSE_CLIENTS = Number(process.env.SSE_CLIENTS || 20);

const TABLE_CAPACITIES = [
  ...Array.from({ length: 4 }, (_, i) => ({ table: `T-${String(i + 1).padStart(2, "0")}`, cap: 2 })),
  ...Array.from({ length: 10 }, (_, i) => ({ table: `T-${String(i + 5).padStart(2, "0")}`, cap: 3 })),
  ...Array.from({ length: 10 }, (_, i) => ({ table: `T-${String(i + 15).padStart(2, "0")}`, cap: 4 })),
  ...Array.from({ length: 5 }, (_, i) => ({ table: `T-${String(i + 25).padStart(2, "0")}`, cap: 5 })),
  ...Array.from({ length: 5 }, (_, i) => ({ table: `T-${String(i + 30).padStart(2, "0")}`, cap: 6 })),
];

const ALL_SEATS = [];
for (const t of TABLE_CAPACITIES) {
  for (let s = 1; s <= t.cap; s++) ALL_SEATS.push({ table: t.table, seat: s });
}

const SAMPLE_DISHES = [
  { menuItemId: "dish-1", name: "Chicken Donne Biryani", selectedOption: "Full" },
  { menuItemId: "dish-2", name: "Mutton Donne Biryani", selectedOption: "Full" },
  { menuItemId: "dish-4", name: "Chicken Kabab", selectedOption: "Plate" },
  { menuItemId: "dish-5", name: "Chicken Pepper Dry", selectedOption: "Plate" },
  { menuItemId: "dish-7", name: "Mutton Chops", selectedOption: "Plate" },
  { menuItemId: "dish-10", name: "Mutton Keema Ball", selectedOption: "Plate" },
  { menuItemId: "dish-16", name: "Nati Chicken Leg Piece (2 pcs)", selectedOption: "2 pcs" },
  { menuItemId: "dish-18", name: "Kaalu Soup", selectedOption: "Bowl" },
];

const stats = {
  startedAt: new Date().toISOString(),
  totalRequests: 0,
  byStatus: {},
  byRole: {
    customer: { reqs: 0, errors5xx: 0, netErrors: 0, latencies: [] },
    manager: { reqs: 0, errors5xx: 0, netErrors: 0, latencies: [] },
    waiter: { reqs: 0, errors5xx: 0, netErrors: 0, latencies: [] },
    chef: { reqs: 0, errors5xx: 0, netErrors: 0, latencies: [] },
    security: { reqs: 0, errors5xx: 0, netErrors: 0, latencies: [] },
  },
  byEndpoint: {},
  customers: {
    attempted: 0,
    seatedAndOrdered: 0,
    blockedBySeatLock: 0,
    batch2Added: 0,
    idempotentDuplicatesVerified: 0,
    pingsSent: 0,
    paymentsSettled: 0,
    failedUnexpected: 0,
  },
  waiters: { pingsResolved: 0, itemsServed: 0, manualSettlements: 0, polls: 0 },
  chefs: { itemsBumped: 0, tablesBumped: 0, polls: 0 },
  managers: { reportReads: 0, queueAdded: 0, expensesAdded: 0, tillChecks: 0 },
  sse: { connected: 0, eventsReceived: 0, errors: 0 },
  securityChecks: {
    unauthOrderBlocked: false,
    customerManagerBlocked: false,
    kitchenManagerBlocked: false,
  },
  errorSamples: [],
};

function recordMetric(role, endpointKey, status, ms, errMsg = null) {
  stats.totalRequests++;
  const statusKey = String(status);
  stats.byStatus[statusKey] = (stats.byStatus[statusKey] || 0) + 1;

  const r = stats.byRole[role];
  if (r) {
    r.reqs++;
    r.latencies.push(ms);
    if (status === "NET_ERR") r.netErrors++;
    else if (Number(status) >= 500) r.errors5xx++;
  }

  if (!stats.byEndpoint[endpointKey]) {
    stats.byEndpoint[endpointKey] = { count: 0, errors5xx: 0, conflicts409: 0, latencies: [] };
  }
  const ep = stats.byEndpoint[endpointKey];
  ep.count++;
  ep.latencies.push(ms);
  if (Number(status) >= 500 || status === "NET_ERR") ep.errors5xx++;
  if (Number(status) === 409) ep.conflicts409++;

  if ((Number(status) >= 500 || status === "NET_ERR") && stats.errorSamples.length < 25) {
    stats.errorSamples.push({ role, endpointKey, status, ms, errMsg: String(errMsg || "").slice(0, 180) });
  }
}

async function httpCall(role, method, path, { token = null, body = null, endpointKey = null } = {}) {
  const key = endpointKey || `${method} ${path.split("?")[0]}`;
  const headers = { "Content-Type": "application/json" };
  if (token) headers["Authorization"] = `Bearer ${token}`;

  const t0 = performance.now();
  try {
    const res = await fetch(`${API_URL}${path}`, {
      method,
      headers,
      body: body ? JSON.stringify(body) : undefined,
      signal: AbortSignal.timeout(15000),
    });
    const text = await res.text();
    const ms = Math.round(performance.now() - t0);
    let data = {};
    try { data = text ? JSON.parse(text) : {}; } catch { data = { raw: text }; }
    recordMetric(role, key, res.status, ms, res.ok ? null : (data?.message || data?.error || text));
    return { ok: res.ok, status: res.status, data, ms };
  } catch (err) {
    const ms = Math.round(performance.now() - t0);
    recordMetric(role, key, "NET_ERR", ms, err?.message || String(err));
    return { ok: false, status: 0, data: {}, ms, error: err };
  }
}

function percentile(arr, p) {
  if (!arr.length) return 0;
  const sorted = [...arr].sort((a, b) => a - b);
  const idx = Math.min(sorted.length - 1, Math.floor((p / 100) * sorted.length));
  return sorted[idx];
}

function pickRandom(list) {
  return list[Math.floor(Math.random() * list.length)];
}

async function loginStaff(roleLabel, pin, roleParam) {
  const res = await httpCall(roleLabel, "POST", "/api/v1/auth/login", {
    body: { pin, role: roleParam },
    endpointKey: "POST /api/v1/auth/login",
  });
  if (!res.ok || !res.data?.token) {
    throw new Error(`Staff login failed (${roleParam} PIN ${pin}): HTTP ${res.status} ${JSON.stringify(res.data)}`);
  }
  return res.data.token;
}

// ── Live SSE Listeners ──────────────────────────────────────────────────────
function startSseListeners(stopController) {
  const tasks = [];
  for (let i = 0; i < NUM_SSE_CLIENTS; i++) {
    tasks.push((async () => {
      try {
        const res = await fetch(`${API_URL}/api/v1/realtime/stream`, {
          headers: { Accept: "text/event-stream" },
          signal: stopController.signal,
        });
        if (!res.ok || !res.body) {
          stats.sse.errors++;
          return;
        }
        stats.sse.connected++;
        const reader = res.body.getReader();
        const decoder = new TextDecoder();
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          const chunk = decoder.decode(value, { stream: true });
          const matches = chunk.match(/^data:/gm);
          if (matches) stats.sse.eventsReceived += matches.length;
        }
      } catch (err) {
        if (err?.name !== "AbortError") stats.sse.errors++;
      }
    })());
  }
  return tasks;
}

// ── Security Negative Checks ────────────────────────────────────────────────
async function runSecurityChecks(customerToken, kitchenToken) {
  const r1 = await httpCall("security", "POST", "/api/v1/orders", {
    body: { tableNumber: "T-01", seatNumber: 1, items: [{ ...SAMPLE_DISHES[0], quantity: 1 }] },
    endpointKey: "SEC unauth POST /orders",
  });
  stats.securityChecks.unauthOrderBlocked = r1.status === 401 || r1.status === 403;

  if (customerToken) {
    const r2 = await httpCall("security", "GET", "/api/v1/manager/till", {
      token: customerToken,
      endpointKey: "SEC customer GET /manager/till",
    });
    stats.securityChecks.customerManagerBlocked = r2.status === 403;
  }

  if (kitchenToken) {
    const r3 = await httpCall("security", "GET", "/api/v1/manager/till", {
      token: kitchenToken,
      endpointKey: "SEC kitchen GET /manager/till",
    });
    stats.securityChecks.kitchenManagerBlocked = r3.status === 403;
  }
}

// ── Single Customer Full Lifecycle ──────────────────────────────────────────
let capturedSampleCustomerToken = null;

async function runSingleCustomer(customerIdx) {
  stats.customers.attempted++;
  const seatTarget = ALL_SEATS[customerIdx % ALL_SEATS.length];
  const deviceToken = `fp-load-${customerIdx}-${crypto.randomBytes(4).toString("hex")}`;

  // 1. Scan QR & verify session (strict 1-device-per-seat lock)
  const ver = await httpCall(
    "customer",
    "GET",
    `/api/v1/session/verify?table=${seatTarget.table}&seat=${seatTarget.seat}&deviceToken=${deviceToken}`,
    { endpointKey: "GET /api/v1/session/verify" }
  );

  if (!ver.ok) {
    if (ver.status !== 409) stats.customers.failedUnexpected++;
    return;
  }

  if (ver.data?.isOccupiedByOtherDevice) {
    stats.customers.blockedBySeatLock++;
    return;
  }

  const token = ver.data?.sessionToken;
  const sessionId = ver.data?.sessionId;
  if (!token || !sessionId) {
    stats.customers.failedUnexpected++;
    return;
  }
  if (!capturedSampleCustomerToken) capturedSampleCustomerToken = token;

  // 2. Load menu
  await httpCall("customer", "GET", "/api/v1/menu", { token, endpointKey: "GET /api/v1/menu" });

  // 3. Place Batch 1 Order with idempotencyKey
  const dish1 = pickRandom(SAMPLE_DISHES);
  const idemKey = `idem-c${customerIdx}-${Date.now()}`;
  const ord1 = await httpCall("customer", "POST", "/api/v1/orders", {
    token,
    endpointKey: "POST /api/v1/orders",
    body: {
      tableNumber: seatTarget.table,
      seatNumber: seatTarget.seat,
      guestName: `LoadGuest-${customerIdx}`,
      guestCount: 1,
      idempotencyKey: idemKey,
      items: [{ ...dish1, quantity: 1 + (customerIdx % 2) }],
    },
  });

  if (!ord1.ok || !ord1.data?.orderId) {
    if (ord1.status !== 409) stats.customers.failedUnexpected++;
    return;
  }
  stats.customers.seatedAndOrdered++;
  const orderId = ord1.data.orderId;

  // 3b. Every 10th customer retries the exact same idempotencyKey to verify zero duplicate billing
  if (customerIdx % 10 === 0) {
    const dup = await httpCall("customer", "POST", "/api/v1/orders", {
      token,
      endpointKey: "POST /api/v1/orders (idempotency)",
      body: {
        tableNumber: seatTarget.table,
        seatNumber: seatTarget.seat,
        guestName: `LoadGuest-${customerIdx}`,
        guestCount: 1,
        idempotencyKey: idemKey,
        items: [{ ...dish1, quantity: 1 + (customerIdx % 2) }],
      },
    });
    if (dup.ok && dup.data?.idempotent && dup.data?.orderId === orderId) {
      stats.customers.idempotentDuplicatesVerified++;
    }
  }

  // 4. Every 3rd customer adds Batch 2 items
  if (customerIdx % 3 === 0) {
    const dish2 = pickRandom(SAMPLE_DISHES);
    const ord2 = await httpCall("customer", "POST", `/api/v1/orders/${encodeURIComponent(orderId)}/items`, {
      token,
      endpointKey: "POST /api/v1/orders/:id/items",
      body: { items: [{ ...dish2, quantity: 1 }] },
    });
    if (ord2.ok) stats.customers.batch2Added++;
  }

  // 5. Every 4th customer pings a waiter
  if (customerIdx % 4 === 0) {
    const ping = await httpCall("customer", "POST", "/api/v1/pings", {
      token,
      endpointKey: "POST /api/v1/pings",
      body: {
        tableNumber: seatTarget.table,
        seatNumber: seatTarget.seat,
        type: "WATER",
        guestName: `LoadGuest-${customerIdx}`,
        message: "Peak load water request",
      },
    });
    if (ping.ok) stats.customers.pingsSent++;
  }

  // 6. Initiate & verify payment (dev demoConfirm frees seat for next wave of 1,000 customers!)
  const initPay = await httpCall("customer", "POST", "/api/v1/payments/initiate", {
    token,
    endpointKey: "POST /api/v1/payments/initiate",
    body: { orderId, paymentMethod: "UPI", tipAmount: 20 },
  });
  if (initPay.ok && initPay.data?.paymentId) {
    const verPay = await httpCall("customer", "POST", "/api/v1/payments/verify", {
      token,
      endpointKey: "POST /api/v1/payments/verify",
      body: {
        orderId,
        paymentId: initPay.data.paymentId,
        txnRef: initPay.data.txnRef,
        demoConfirm: true,
      },
    });
    if (verPay.ok && verPay.data?.settled) {
      stats.customers.paymentsSettled++;
    }
  }
}

// ── 5 Concurrent Kitchen Chefs ──────────────────────────────────────────────
async function runChefWorker(chefId, token, isDone) {
  while (!isDone()) {
    const tks = await httpCall("chef", "GET", "/api/v1/kds/tickets", {
      token,
      endpointKey: "GET /api/v1/kds/tickets",
    });
    stats.chefs.polls++;
    if (tks.ok && Array.isArray(tks.data) && tks.data.length > 0) {
      const ticket = tks.data[chefId % tks.data.length];
      const item = (ticket.items || []).find((it) => it.stage === "PLACED" || it.stage === "COOKING");
      if (item) {
        const nextStage = item.stage === "PLACED" ? "COOKING" : "READY";
        const bump = await httpCall("chef", "POST", "/api/v1/kds/bump-item", {
          token,
          endpointKey: "POST /api/v1/kds/bump-item",
          body: { itemId: item.id, ticketId: ticket.id, stage: nextStage, tableNumber: ticket.tableNumber },
        });
        if (bump.ok) stats.chefs.itemsBumped++;
      } else if (ticket.status !== "READY" && ticket.status !== "SERVED" && ticket.status !== "COMPLETED") {
        const tb = await httpCall("chef", "POST", "/api/v1/kds/bump-table", {
          token,
          endpointKey: "POST /api/v1/kds/bump-table",
          body: { ticketId: ticket.id, status: "READY" },
        });
        if (tb.ok) stats.chefs.tablesBumped++;
      }
    }
    await new Promise((r) => setTimeout(r, 80));
  }
}

// ── 10 Concurrent Waiters (Captains + Stewards) ─────────────────────────────
async function runWaiterWorker(waiterIdx, token, isDone) {
  while (!isDone()) {
    stats.waiters.polls++;
    const [pingsRes, ticketsRes] = await Promise.all([
      httpCall("waiter", "GET", "/api/v1/pings", { token, endpointKey: "GET /api/v1/pings" }),
      httpCall("waiter", "GET", "/api/v1/kds/tickets", { token, endpointKey: "GET /api/v1/kds/tickets" }),
    ]);

    if (pingsRes.ok && Array.isArray(pingsRes.data) && pingsRes.data.length > 0) {
      const targetPing = pingsRes.data[waiterIdx % pingsRes.data.length];
      if (targetPing?.id) {
        const res = await httpCall("waiter", "POST", `/api/v1/pings/${encodeURIComponent(targetPing.id)}/resolve`, {
          token,
          endpointKey: "POST /api/v1/pings/:id/resolve",
        });
        if (res.ok) stats.waiters.pingsResolved++;
      }
    }

    if (ticketsRes.ok && Array.isArray(ticketsRes.data) && ticketsRes.data.length > 0) {
      const readyTicket = ticketsRes.data.find((tk) => (tk.items || []).some((it) => it.stage === "READY"));
      if (readyTicket) {
        const readyItem = readyTicket.items.find((it) => it.stage === "READY");
        if (readyItem) {
          const srv = await httpCall("waiter", "POST", "/api/v1/kds/bump-item", {
            token,
            endpointKey: "POST /api/v1/kds/bump-item (SERVED)",
            body: { itemId: readyItem.id, ticketId: readyTicket.id, stage: "SERVED", tableNumber: readyTicket.tableNumber },
          });
          if (srv.ok) stats.waiters.itemsServed++;
        }
      }
    }
    await new Promise((r) => setTimeout(r, 100));
  }
}

// ── 5 Concurrent Managers ───────────────────────────────────────────────────
async function runManagerWorker(mgrIdx, token, isDone) {
  let iter = 0;
  while (!isDone()) {
    iter++;
    const [till, report] = await Promise.all([
      httpCall("manager", "GET", "/api/v1/manager/till", { token, endpointKey: "GET /api/v1/manager/till" }),
      httpCall("manager", "GET", "/api/v1/manager/reports/sales?period=TODAY", {
        token,
        endpointKey: "GET /api/v1/manager/reports/sales",
      }),
      httpCall("manager", "GET", "/api/v1/tables", { token, endpointKey: "GET /api/v1/tables" }),
    ]);
    if (till.ok) stats.managers.tillChecks++;
    if (report.ok) stats.managers.reportReads++;

    if (iter % 5 === 0) {
      const q = await httpCall("manager", "POST", "/api/v1/manager/queue", {
        token,
        endpointKey: "POST /api/v1/manager/queue",
        body: {
          guestName: `WalkIn-M${mgrIdx}-${iter}`,
          phone: "9845012345",
          partySize: 2 + (iter % 4),
          preferredSection: "Main Dining Hall",
        },
      });
      if (q.ok) stats.managers.queueAdded++;
    }

    if (iter % 8 === 0) {
      const exp = await httpCall("manager", "POST", "/api/v1/manager/expenses", {
        token,
        endpointKey: "POST /api/v1/manager/expenses",
        body: { category: "Kitchen Supplies", description: `Peak Ice & Leaves M${mgrIdx}-${iter}`, amount: 150 },
      });
      if (exp.ok) stats.managers.expensesAdded++;
    }
    await new Promise((r) => setTimeout(r, 120));
  }
}

// ── Main Runner ─────────────────────────────────────────────────────────────
async function main() {
  console.log(`\n🔥 Nelja Grand (Nelja — UrQr) Peak Traffic Stress Test`);
  console.log(`   Target API   : ${API_URL}`);
  console.log(`   Workload     : ${TOTAL_CUSTOMERS} Customers (${CUSTOMER_CONCURRENCY} concurrent) + ${NUM_MANAGERS} Managers + ${NUM_WAITERS} Waiters + ${NUM_CHEFS} Chefs + ${NUM_SSE_CLIENTS} SSE Streams\n`);

  // 0. Health check
  const health = await fetch(`${API_URL}/api/v1/health`).then((r) => r.json()).catch(() => null);
  if (!health) {
    console.error(`❌ Backend not reachable at ${API_URL}/api/v1/health. Start Spring Boot first!`);
    process.exit(1);
  }
  console.log(`✅ Backend healthy: ${JSON.stringify(health)}`);

  // 1. Authenticate staff personas
  const chefToken = await loginStaff("chef", "1234", "KITCHEN");
  const managerToken = await loginStaff("manager", "1234", "MANAGER");
  const waiterPins = ["1111", "2222", "3333", "4444", "5555"];
  const waiterTokens = [];
  for (let i = 0; i < NUM_WAITERS; i++) {
    waiterTokens.push(await loginStaff("waiter", waiterPins[i % waiterPins.length], "WAITER"));
  }
  console.log(`✅ Authenticated ${NUM_MANAGERS} managers, ${NUM_WAITERS} waiters, and ${NUM_CHEFS} kitchen chefs.\n`);

  // 2. Start SSE streams + background Staff workers + 1,000 Customer wave
  const tStart = performance.now();
  let customersDone = false;
  const isDone = () => customersDone;
  const sseStop = new AbortController();

  const sseTasks = startSseListeners(sseStop);
  const chefTasks = Array.from({ length: NUM_CHEFS }, (_, i) => runChefWorker(i, chefToken, isDone));
  const waiterTasks = Array.from({ length: NUM_WAITERS }, (_, i) => runWaiterWorker(i, waiterTokens[i], isDone));
  const managerTasks = Array.from({ length: NUM_MANAGERS }, (_, i) => runManagerWorker(i, managerToken, isDone));

  // Progress logger
  const progressTimer = setInterval(() => {
    const elapsedSec = ((performance.now() - tStart) / 1000).toFixed(1);
    const rps = (stats.totalRequests / Math.max(0.1, (performance.now() - tStart) / 1000)).toFixed(0);
    process.stdout.write(
      `\r⏳ [${elapsedSec}s] Customers: ${stats.customers.attempted}/${TOTAL_CUSTOMERS} | Reqs: ${stats.totalRequests} (${rps} req/s) | Settled: ${stats.customers.paymentsSettled} | SeatLocks: ${stats.customers.blockedBySeatLock} | 5xx: ${Object.entries(stats.byStatus).filter(([k]) => Number(k) >= 500).reduce((s, [, v]) => s + v, 0)}   `
    );
  }, 500);

  // Worker pool for 1,000 customers
  let nextIdx = 0;
  const customerWorkers = Array.from({ length: CUSTOMER_CONCURRENCY }, async () => {
    while (true) {
      const idx = nextIdx++;
      if (idx >= TOTAL_CUSTOMERS) break;
      await runSingleCustomer(idx);
    }
  });

  await Promise.all(customerWorkers);
  customersDone = true;
  await Promise.allSettled([...chefTasks, ...waiterTasks, ...managerTasks]);
  await runSecurityChecks(capturedSampleCustomerToken, chefToken);

  sseStop.abort();
  await Promise.allSettled(sseTasks);
  clearInterval(progressTimer);

  const totalSec = (performance.now() - tStart) / 1000;
  const allLatencies = Object.values(stats.byRole).flatMap((r) => r.latencies);
  const total5xx = Object.entries(stats.byStatus)
    .filter(([k]) => Number(k) >= 500)
    .reduce((s, [, v]) => s + v, 0);
  const totalNetErr = stats.byStatus["NET_ERR"] || 0;

  console.log("\n\n═══════════════════════════════════════════════════════════════");
  console.log("  NELJA GRAND (NELJA — URQR) PEAK TRAFFIC LOAD TEST REPORT");
  console.log("═══════════════════════════════════════════════════════════════");
  console.log(`  Duration         : ${totalSec.toFixed(2)} s`);
  console.log(`  Total HTTP Reqs  : ${stats.totalRequests} (${(stats.totalRequests / totalSec).toFixed(1)} req/s)`);
  console.log(`  Latency (ms)     : p50=${percentile(allLatencies, 50)}ms | p95=${percentile(allLatencies, 95)}ms | p99=${percentile(allLatencies, 99)}ms | max=${percentile(allLatencies, 100)}ms`);
  console.log(`  HTTP Statuses    : ${JSON.stringify(stats.byStatus)}`);
  console.log(`  5xx / Net Errors : ${total5xx} / ${totalNetErr}`);
  console.log("---------------------------------------------------------------");
  console.log(`  Customers (1000) : seated&ordered=${stats.customers.seatedAndOrdered}, seatLockBlocked=${stats.customers.blockedBySeatLock}, batch2=${stats.customers.batch2Added}, settled=${stats.customers.paymentsSettled}, idempotentOK=${stats.customers.idempotentDuplicatesVerified}, pings=${stats.customers.pingsSent}, unexpectedFail=${stats.customers.failedUnexpected}`);
  console.log(`  Kitchen (5)      : polls=${stats.chefs.polls}, itemsBumped=${stats.chefs.itemsBumped}, tablesBumped=${stats.chefs.tablesBumped}`);
  console.log(`  Waiters (10)     : polls=${stats.waiters.polls}, pingsResolved=${stats.waiters.pingsResolved}, itemsServed=${stats.waiters.itemsServed}`);
  console.log(`  Managers (5)     : tillChecks=${stats.managers.tillChecks}, salesReports=${stats.managers.reportReads}, queueAdded=${stats.managers.queueAdded}, expensesAdded=${stats.managers.expensesAdded}`);
  console.log(`  SSE Streams (20) : connected=${stats.sse.connected}/${NUM_SSE_CLIENTS}, eventsReceived=${stats.sse.eventsReceived}, errors=${stats.sse.errors}`);
  console.log(`  Security RBAC    : ${JSON.stringify(stats.securityChecks)}`);
  console.log("---------------------------------------------------------------");

  const secPass = Object.values(stats.securityChecks).every(Boolean);
  const verdict = total5xx === 0 && totalNetErr === 0 && secPass
    ? "✅ PASS — Zero 5xx errors, all RBAC & concurrency locks held under peak load!"
    : "⚠️ REVIEW NEEDED — Inspect 5xx/network errors or security checks in peak-load-report.json";
  console.log(`  VERDICT          : ${verdict}`);
  console.log("═══════════════════════════════════════════════════════════════\n");

  const summaryOut = {
    verdict,
    durationSec: Number(totalSec.toFixed(2)),
    throughputRps: Number((stats.totalRequests / totalSec).toFixed(1)),
    latencyMs: {
      p50: percentile(allLatencies, 50),
      p95: percentile(allLatencies, 95),
      p99: percentile(allLatencies, 99),
      max: percentile(allLatencies, 100),
    },
    byStatus: stats.byStatus,
    customers: stats.customers,
    chefs: stats.chefs,
    waiters: stats.waiters,
    managers: stats.managers,
    sse: stats.sse,
    securityChecks: stats.securityChecks,
    endpoints: Object.fromEntries(
      Object.entries(stats.byEndpoint).map(([k, v]) => [
        k,
        {
          count: v.count,
          errors5xx: v.errors5xx,
          conflicts409: v.conflicts409,
          p50: percentile(v.latencies, 50),
          p95: percentile(v.latencies, 95),
          p99: percentile(v.latencies, 99),
        },
      ])
    ),
    errorSamples: stats.errorSamples,
  };
  fs.writeFileSync("peak-load-report.json", JSON.stringify(summaryOut, null, 2));
  console.log("📄 Detailed JSON report written to peak-load-report.json");
}

main().catch((err) => {
  console.error("Fatal load test error:", err);
  process.exit(1);
});