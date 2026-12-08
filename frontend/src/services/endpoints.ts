import { apiRequest, setAuthToken } from "./apiClient";

export const authApi = {
  async login(pin: string, role?: string, staffId?: string) {
    const res = await apiRequest<{
      success: boolean;
      token: string;
      staffId: string;
      name: string;
      role: string;
      assignedSection: string;
    }>("/api/v1/auth/login", {
      method: "POST",
      body: JSON.stringify({ pin, role, staffId }),
    });
    if (res.token) setAuthToken(res.token);
    return res;
  },
  me: () => apiRequest<any>("/api/v1/auth/me"),
  logout: () => setAuthToken(null),
};

export const sessionApi = {
  verify: (params: { table: string; seat?: number; deviceToken?: string; sig?: string }) => {
    const qs = new URLSearchParams({ table: params.table });
    if (params.seat) qs.set("seat", String(params.seat));
    if (params.deviceToken) qs.set("deviceToken", params.deviceToken);
    if (params.sig) qs.set("sig", params.sig);
    return apiRequest<any>(`/api/v1/session/verify?${qs.toString()}`);
  },
  async transfer(payload: { deviceToken?: string; orderId: string; toTable: string; toSeat: number }) {
    const res = await apiRequest<any>("/api/v1/session/transfer", { method: "POST", body: JSON.stringify(payload) });
    if (res?.sessionToken) setAuthToken(res.sessionToken);
    return res;
  },
  qrSignatures: () => apiRequest<any>("/api/v1/qr/signatures"),
};

export const menuApi = {
  getAll: () => apiRequest<any[]>("/api/v1/menu"),
  toggle86: (payload: { itemId: string; is86?: boolean; prepDelayMinutes?: number }) =>
    apiRequest<any>("/api/v1/kds/toggle-86", { method: "POST", body: JSON.stringify(payload) }),
};

export const orderApi = {
  getActive: (tableNumber?: string) =>
    apiRequest<any[]>(tableNumber ? `/api/v1/orders?tableNumber=${encodeURIComponent(tableNumber)}` : "/api/v1/orders"),
  create: (payload: any) =>
    apiRequest<any>("/api/v1/orders", { method: "POST", body: JSON.stringify(payload) }),
  addItems: (orderId: string, payload: any) =>
    apiRequest<any>(`/api/v1/orders/${encodeURIComponent(orderId)}/items`, { method: "POST", body: JSON.stringify(payload) }),
};

export const kdsApi = {
  getTickets: (tableNumber?: string) =>
    apiRequest<any[]>(tableNumber ? `/api/v1/kds/tickets?tableNumber=${encodeURIComponent(tableNumber)}` : "/api/v1/kds/tickets"),
  bumpItem: (payload: { itemId: string; ticketId?: string; stage?: string; tableNumber?: string }) =>
    apiRequest<any>("/api/v1/kds/bump-item", { method: "POST", body: JSON.stringify(payload) }),
  bumpItemsBatch: (itemIds: string[], stage: string) =>
    apiRequest<any>("/api/v1/kds/bump-items-batch", { method: "POST", body: JSON.stringify({ itemIds, stage }) }),
  bumpTable: (ticketId: string, status = "READY") =>
    apiRequest<any>("/api/v1/kds/bump-table", { method: "POST", body: JSON.stringify({ ticketId, status }) }),
};

export const tableApi = {
  getAll: () => apiRequest<any[]>("/api/v1/tables"),
  seat: (payload: { tableNumber: string; guestCount: number; serverName?: string; captainName?: string }) =>
    apiRequest<any>("/api/v1/tables/seat", { method: "POST", body: JSON.stringify(payload) }),
  vacate: (payload: { tableNumber: string; seatNumber?: number; voidReason?: string; compOrder?: boolean }) =>
    apiRequest<any>("/api/v1/tables/vacate", { method: "POST", body: JSON.stringify(payload) }),
  merge: (primaryTableNumber: string, peerTableNumbers: string[], confirm = true) =>
    apiRequest<any>("/api/v1/tables/merge", { method: "POST", body: JSON.stringify({ primaryTableNumber, peerTableNumbers, confirm }) }),
  unmerge: (tableNumber: string) =>
    apiRequest<any>("/api/v1/tables/unmerge", { method: "POST", body: JSON.stringify({ tableNumber }) }),
  mergeChairs: (tableNumber: string, seatNumbers: number[]) =>
    apiRequest<any>("/api/v1/tables/chairs/merge", { method: "POST", body: JSON.stringify({ tableNumber, seatNumbers }) }),
};

export const paymentApi = {
  initiate: (payload: { orderId: string; paymentMethod?: string; tipAmount?: number; promoCode?: string }) =>
    apiRequest<any>("/api/v1/payments/initiate", { method: "POST", body: JSON.stringify(payload) }),
  verify: (payload: {
    orderId?: string;
    paymentId?: string;
    txnRef?: string;
    razorpayOrderId?: string;
    razorpayPaymentId?: string;
    razorpaySignature?: string;
    demoConfirm?: boolean;
  }) => apiRequest<any>("/api/v1/payments/verify", { method: "POST", body: JSON.stringify(payload) }),
  manual: (payload: {
    orderId?: string;
    tableNumber: string;
    seatNumber?: number;
    paymentMethod: string;
    amount?: number;
    tipAmount?: number;
    discountAmount?: number;
    cashTendered?: number;
    bankUtr?: string;
    collectedBy?: string;
    collectedAtCounter?: boolean;
    vacateAfter?: boolean;
  }) => apiRequest<any>("/api/v1/payments/manual", { method: "POST", body: JSON.stringify(payload) }),
};

export const settlementApi = {
  getSessions: (tableNumber?: string) =>
    apiRequest<any>(tableNumber ? `/api/v1/settlement/session?tableNumber=${encodeURIComponent(tableNumber)}` : "/api/v1/settlement/session"),
  mutate: (payload: Record<string, unknown>) =>
    apiRequest<any>("/api/v1/settlement/session", { method: "POST", body: JSON.stringify(payload) }),
};

export const pingApi = {
  getPending: () => apiRequest<any[]>("/api/v1/pings"),
  create: (payload: { tableNumber: string; seatNumber?: number; type?: string; guestName?: string; message?: string }) =>
    apiRequest<any>("/api/v1/pings", { method: "POST", body: JSON.stringify(payload) }),
  resolve: (pingId: string) =>
    apiRequest<any>(`/api/v1/pings/${encodeURIComponent(pingId)}/resolve`, { method: "POST" }),
};

export const receiptApi = {
  send: (payload: Record<string, unknown>) =>
    apiRequest<any>("/api/v1/receipts/send", { method: "POST", body: JSON.stringify(payload) }),
};

export const managerApi = {
  getShift: () => apiRequest<any>("/api/v1/manager/shift"),
  updateFloat: (openingFloat: number) =>
    apiRequest<any>("/api/v1/manager/shift/float", { method: "PUT", body: JSON.stringify({ openingFloat }) }),
  toggleCounterLock: (locked: boolean) =>
    apiRequest<any>("/api/v1/manager/shift/counter-lock", { method: "PUT", body: JSON.stringify({ locked }) }),
  getCashTill: () => apiRequest<any>("/api/v1/manager/till"),
  getQueue: () => apiRequest<any[]>("/api/v1/manager/queue"),
  addQueue: (payload: { guestName: string; phone?: string; partySize: number; preferredSection: string }) =>
    apiRequest<any>("/api/v1/manager/queue", { method: "POST", body: JSON.stringify(payload) }),
  seatQueue: (tokenId: string, tableNumber?: string) =>
    apiRequest<any>(`/api/v1/manager/queue/${encodeURIComponent(tokenId)}/seat`, {
      method: "POST",
      body: JSON.stringify({ tableNumber }),
    }),
  cancelQueue: (tokenId: string) =>
    apiRequest<any>(`/api/v1/manager/queue/${encodeURIComponent(tokenId)}`, { method: "DELETE" }),
  getStaff: () => apiRequest<any[]>("/api/v1/manager/staff"),
  cashHandover: (staffId: string, amount: number) =>
    apiRequest<any>("/api/v1/manager/staff/cash-handover", { method: "POST", body: JSON.stringify({ staffId, amount }) }),
  payTip: (staffId: string, amount: number) =>
    apiRequest<any>("/api/v1/manager/staff/pay-tip", { method: "POST", body: JSON.stringify({ staffId, amount }) }),
  getPromos: () => apiRequest<any[]>("/api/v1/manager/promos"),
  createPromo: (payload: { code: string; title: string; discountType: "PERCENT" | "FLAT"; discountValue: number; minOrderAmount?: number }) =>
    apiRequest<any>("/api/v1/manager/promos", { method: "POST", body: JSON.stringify(payload) }),
  togglePromo: (promoId: string) =>
    apiRequest<any>(`/api/v1/manager/promos/${encodeURIComponent(promoId)}/toggle`, { method: "PATCH" }),
  getExpenses: () => apiRequest<any[]>("/api/v1/manager/expenses"),
  addExpense: (payload: { category: string; description: string; amount: number }) =>
    apiRequest<any>("/api/v1/manager/expenses", { method: "POST", body: JSON.stringify(payload) }),
  salesReport: (period = "TODAY", from?: string, to?: string) => {
    const qs = new URLSearchParams({ period });
    if (from) qs.set("from", from);
    if (to) qs.set("to", to);
    return apiRequest<any>(`/api/v1/manager/reports/sales?${qs.toString()}`);
  },
  getHardware: () => apiRequest<any[]>("/api/v1/manager/hardware"),
  pingHardware: (deviceId: string) =>
    apiRequest<any>(`/api/v1/manager/hardware/${encodeURIComponent(deviceId)}/ping`, { method: "POST" }),
};
