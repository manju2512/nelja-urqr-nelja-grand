import { authApi, managerApi } from '../services/endpoints';
import { create } from 'zustand';
import { ManagerScreenId, ManagerProfile, ShiftInfo, QueueToken, PettyExpense, StaffRosterMember, HardwareDevice, PromoRule } from '../types/manager';

export const MANAGER_PROFILES: ManagerProfile[] = [
  { id: 'mgr-1', name: 'MANJUNATH (GENERAL MANAGER)', role: 'General Manager' },
  { id: 'mgr-2', name: 'RAGHAV (FLOOR LEAD)', role: 'Floor Lead' },
  { id: 'mgr-3', name: 'RAMESH (HEAD CASHIER)', role: 'Head Cashier' },
];

export const INITIAL_SHIFTS: ShiftInfo[] = [
  { name: 'DINNER SERVICE', timeRange: '18:00 - 24:00', status: 'ACTIVE' },
  { name: 'LUNCH SERVICE', timeRange: '11:30 - 16:00', status: 'CLOSED' },
  { name: 'MORNING PREP', timeRange: '06:30 - 10:30', status: 'CLOSED' },
];

export const INITIAL_STAFF_ROSTER: StaffRosterMember[] = [
  { id: 'st-1', name: 'Captain Ramesh', role: 'Floor Captain', assignedSection: 'SECTION A (Ground AC)', tablesCount: 4, status: 'ACTIVE', phone: '+91 98450 11223', cashCollected: 0, cashHandedOver: 0, tipsEarned: 0, tipsPaid: 0 },
  { id: 'st-2', name: 'Captain Suresh', role: 'Floor Captain', assignedSection: 'SECTION B (Family AC)', tablesCount: 3, status: 'ACTIVE', phone: '+91 98450 22334', cashCollected: 0, cashHandedOver: 0, tipsEarned: 0, tipsPaid: 0 },
  { id: 'st-3', name: 'Captain Vijay', role: 'Floor Captain', assignedSection: 'SECTION C (Terrace VIP)', tablesCount: 1, status: 'ACTIVE', phone: '+91 98450 33445', cashCollected: 0, cashHandedOver: 0, tipsEarned: 0, tipsPaid: 0 },
  { id: 'st-4', name: 'Captain Nayana', role: 'Floor Captain', assignedSection: 'SECTION C (Terrace VIP)', tablesCount: 2, status: 'ACTIVE', phone: '+91 98450 77889', cashCollected: 0, cashHandedOver: 0, tipsEarned: 0, tipsPaid: 0 },
  { id: 'st-5', name: 'Kiran K.', role: 'Senior Waiter', assignedSection: 'SECTION A', tablesCount: 2, status: 'ACTIVE', phone: '+91 98450 44556', cashCollected: 0, cashHandedOver: 0, tipsEarned: 0, tipsPaid: 0 },
  { id: 'st-6', name: 'Anand R.', role: 'Waiter', assignedSection: 'SECTION B', tablesCount: 2, status: 'ON BREAK', phone: '+91 98450 55667', cashCollected: 0, cashHandedOver: 0, tipsEarned: 0, tipsPaid: 0 },
  { id: 'st-7', name: 'Sunil G.', role: 'Busboy', assignedSection: 'ALL SECTIONS', tablesCount: 8, status: 'ACTIVE', phone: '+91 98450 66778', cashCollected: 0, cashHandedOver: 0, tipsEarned: 0, tipsPaid: 0 },
];

export const INITIAL_HARDWARE: HardwareDevice[] = [
  { id: 'hw-1', name: 'Billing Desk Thermal 80mm', type: 'PRINTER', location: 'Cashier Counter 01', status: 'ONLINE', details: 'Paper Roll: 85% • USB + LAN' },
  { id: 'hw-2', name: 'Kitchen KDS Dum Biryani Printer', type: 'PRINTER', location: 'Dum Pot Station', status: 'ONLINE', details: 'Thermal 80mm • Auto-Cutter OK' },
  { id: 'hw-3', name: 'Tandoor & Starters KOT Printer', type: 'PRINTER', location: 'Tandoor Kitchen', status: 'ONLINE', details: 'Thermal 80mm • High Temp Rib' },
  { id: 'hw-4', name: 'HDFC EDC Swipe POS Machine', type: 'EDC', location: 'Billing Counter', status: 'ONLINE', details: 'Battery 94% • 4G GPRS + WiFi' },
  { id: 'hw-5', name: 'Pine Labs QR Soundbox', type: 'EDC', location: 'Cash Counter', status: 'ONLINE', details: 'Instant Voice Audio Alerts OK' },
  { id: 'hw-6', name: 'Cash Drawer Solenoid Kick', type: 'DRAWER', location: 'Under Counter 01', status: 'ONLINE', details: 'Triggered on Cash Settlement' },
];

export const INITIAL_PROMOS: PromoRule[] = [
  { id: 'pr-0', code: 'B1G1', title: 'Sunday Special', discountPercent: 50, minBillAmount: 1500, isActive: true, description: 'Buy 1 Get 1 Free', timing: '5 AM - 12 PM', dateRange: '15 Oct 2026 - 16 Oct 2026' },
  { id: 'pr-1', code: 'HAPPYHOUR10', title: 'Happy Hours (4 PM - 7 PM)', discountPercent: 10, minBillAmount: 500, isActive: true, description: '10% Flat on Dine-in Orders', timing: '4 PM - 7 PM', dateRange: 'Daily' },
  { id: 'pr-2', code: 'WEEKENDCOMBO', title: 'Weekend Family Feast', discountPercent: 15, minBillAmount: 1500, isActive: true, description: '15% on Biryani Pots & Starters', timing: 'All Day', dateRange: 'Sat - Sun' },
  { id: 'pr-3', code: 'CORP10', title: 'Corporate Tech Park Badge', discountPercent: 10, minBillAmount: 800, isActive: false, description: '10% with verified Corporate ID', timing: '12 PM - 4 PM', dateRange: 'Mon - Fri' },
  { id: 'pr-4', code: 'MGROVERRIDE', title: 'Manager Goodwill / Apology', discountPercent: 20, minBillAmount: 0, isActive: true, description: 'Manager Auth Required for food delay or guest issue' },
];

interface ManagerStoreState {
  currentScreen: ManagerScreenId;
  viewMode: 'single' | 'all';
  activeManager: ManagerProfile;
  activeShift: ShiftInfo;
  isAuthenticated: boolean;
  pinInput: string;
  openingFloat: number;
  setOpeningFloat: (val: number) => void;
  hydrateManagerData: () => Promise<void>;
  selectedTableNumber: string;
  selectedSeatNumber: 'ALL' | number;
  
  // Dynamic lists
  queueTokens: QueueToken[];
  pettyExpenses: PettyExpense[];
  staffRoster: StaffRosterMember[];
  hardwareDevices: HardwareDevice[];
  promos: PromoRule[];
  
  // Actions
  setCurrentScreen: (id: ManagerScreenId) => void;
  setViewMode: (mode: 'single' | 'all') => void;
  setActiveManager: (profile: ManagerProfile) => void;
  setActiveShift: (shift: ShiftInfo) => void;
  enterPinDigit: (digit: string) => void;
  clearPin: () => void;
  deletePinDigit: () => void;
  verifyPin: () => boolean;
  logout: () => void;
  setSelectedTableNumber: (num: string) => void;
  setSelectedSeatNumber: (seat: 'ALL' | number) => void;
  
  // Queue actions
  addQueueToken: (guestName: string, phone: string, pax: number, section: string) => void;
  updateQueueStatus: (id: string, status: QueueToken['status']) => void;
  
  // Petty expense actions
  addPettyExpense: (desc: string, category: PettyExpense['category'], amount: number, paidTo: string) => void;
  
  // Staff actions
  updateStaffStatus: (id: string, status: StaffRosterMember['status']) => void;
  reconcileStaffCash: (id: string, amountHandedOver: number) => Promise<boolean>;
  payStaffTip: (id: string, amount: number) => Promise<boolean>;
  recordStaffCashCollection: (staffNameOrSection: string, amount: number) => void;
  
  // Hardware actions
  toggleHardwareStatus: (id: string) => void;
  
  // Promo actions
  togglePromo: (id: string) => void;
  addPromo: (promo: Omit<PromoRule, 'id'>) => void;
}

export const useManagerStore = create<ManagerStoreState>((set, get) => ({
  currentScreen: 1,
  viewMode: 'single',
  activeManager: MANAGER_PROFILES[0],
  activeShift: INITIAL_SHIFTS[0],
  isAuthenticated: false, // Default unlocked for ease of testing all screens
  pinInput: '',
  openingFloat: 50000,
  setOpeningFloat: (val: number) => {
    set({ openingFloat: val });
    managerApi.updateFloat(val).catch(() => {});
  },
  hydrateManagerData: async () => {
    try {
      const [shift, queue, staff, promos, expenses, hardware] = await Promise.allSettled([
        managerApi.getShift(),
        managerApi.getQueue(),
        managerApi.getStaff(),
        managerApi.getPromos(),
        managerApi.getExpenses(),
        managerApi.getHardware(),
      ]);
      const patch: Record<string, any> = {};
      if (shift.status === 'fulfilled' && shift.value?.openingFloat !== undefined) {
        patch.openingFloat = Number(shift.value.openingFloat);
      }
      if (queue.status === 'fulfilled' && Array.isArray(queue.value)) {
        patch.queueTokens = queue.value.map((q: any) => ({
          id: q.id,
          tokenNumber: q.tokenNumber,
          guestName: q.guestName,
          phone: q.phone || '',
          pax: q.partySize,
          section: q.preferredSection,
          status: q.status,
          waitTimeMins: Math.max(0, Math.floor((Date.now() - new Date(q.createdAt).getTime()) / 60000)),
        }));
      }
      if (staff.status === 'fulfilled' && Array.isArray(staff.value)) {
        patch.staffRoster = staff.value.map((s: any) => ({
          id: s.id,
          name: s.name,
          role: s.role,
          assignedSection: s.assignedSection, section: s.assignedSection, phone: '',
          status: s.status,
          cashCollected: Number(s.cashCollected ?? 0),
          cashHandedOver: Number(s.cashHandedOver ?? 0),
          tipsEarned: Number(s.tipsEarned ?? 0),
          tipsPaid: Number(s.tipsPaid ?? 0),
          tablesCount: 0,
        }));
      }
      if (promos.status === 'fulfilled' && Array.isArray(promos.value)) {
        patch.promos = promos.value.map((p: any) => ({
          id: p.id,
          code: p.code,
          title: p.title,
          discountType: p.discountType,
          discountPercent: p.discountType === 'PERCENT' ? Number(p.discountValue) : 0,
          discountValue: Number(p.discountValue),
          minOrder: Number(p.minOrderAmount ?? 0),
          isActive: Boolean(p.active), active: Boolean(p.active), minBillAmount: Number(p.minOrderAmount ?? 0), description: p.title,
        }));
      }
      if (expenses.status === 'fulfilled' && Array.isArray(expenses.value)) {
        patch.pettyExpenses = expenses.value.map((e: any) => ({
          id: e.id,
          category: e.category,
          description: e.description,
          amount: Number(e.amount),
          paidBy: e.recordedBy, paidTo: e.category, voucherNumber: e.id, time: new Date(e.createdAt).toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' }),
        }));
      }
      if (hardware.status === 'fulfilled' && Array.isArray(hardware.value)) {
        patch.hardwareDevices = hardware.value.map((h: any) => ({
          id: h.id,
          name: h.name,
          type: h.deviceType,
          location: h.location,
          ip: h.ipAddress,
          status: h.status,
          paperLevel: h.paperLevelPct, details: `${h.location} • ${h.ipAddress || 'LAN'} • Paper ${h.paperLevelPct}%`,
        }));
      }
      if (Object.keys(patch).length > 0) set(patch);
    } catch {
      // Keep current store state if offline
    }
  },
  selectedTableNumber: 'T-01',
  selectedSeatNumber: 'ALL',
  
  queueTokens: [],
  pettyExpenses: [],
  staffRoster: INITIAL_STAFF_ROSTER,
  hardwareDevices: INITIAL_HARDWARE,
  promos: INITIAL_PROMOS,

  setCurrentScreen: (id) => set({ currentScreen: id }),
  setViewMode: (mode) => set({ viewMode: mode }),
  setActiveManager: (profile) => set({ activeManager: profile }),
  setActiveShift: (shift) => set({ activeShift: shift }),
  
  enterPinDigit: (digit) => set((s) => ({ pinInput: (s.pinInput + digit).slice(0, 4) })),
  clearPin: () => set({ pinInput: '' }),
  deletePinDigit: () => set((s) => ({ pinInput: s.pinInput.slice(0, -1) })),
  verifyPin: () => {
    // Authentication is verified exclusively by POST /api/v1/auth/login in ScreenM1Login.
    return get().isAuthenticated;
  },
  logout: () => {
    authApi.logout();
    set({ isAuthenticated: false, pinInput: '', currentScreen: 1 });
  },
  setSelectedTableNumber: (num) => set({ selectedTableNumber: num }),
  setSelectedSeatNumber: (seat) => set({ selectedSeatNumber: seat }),
  
  addQueueToken: (guestName, phone, pax, section) => {
    const tempId = 'q-' + Date.now();
    const tokenNum = `T-${Math.floor(100 + Math.random() * 900)}`;
    const newToken: QueueToken = {
      id: tempId,
      tokenNumber: tokenNum,
      guestName: guestName || 'Guest',
      phone: phone || '+91 99999 00000',
      pax: pax || 2,
      section: section || 'Ground AC',
      waitTimeMins: 0,
      status: 'WAITING',
      timestamp: new Date().toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' }),
    };
    set((s) => ({ queueTokens: [...s.queueTokens, newToken] }));
    managerApi.addQueue({
      guestName: newToken.guestName,
      phone: newToken.phone,
      partySize: newToken.pax,
      preferredSection: newToken.section,
    }).then((saved: any) => {
      if (saved?.id) {
        set((s) => ({
          queueTokens: s.queueTokens.map((q) =>
            q.id === tempId ? { ...q, id: saved.id, tokenNumber: saved.tokenNumber || q.tokenNumber } : q
          ),
        }));
      }
    }).catch(() => {});
  },
  updateQueueStatus: (id, status) => {
    set((s) => ({
      queueTokens: s.queueTokens.map((q) => (q.id === id ? { ...q, status } : q)),
    }));
    if (status === 'SEATED') {
      managerApi.seatQueue(id).catch(() => {});
    } else if (String(status) === 'CANCELLED') {
      managerApi.cancelQueue(id).catch(() => {});
    }
  },
  
  addPettyExpense: (description, category, amount, paidTo) => {
    const tempId = 'pe-' + Date.now();
    const newExp: PettyExpense = {
      id: tempId,
      voucherNumber: `V-${Math.floor(800 + Math.random() * 199)}`,
      description,
      category,
      amount,
      paidTo,
      paidBy: get().activeManager.name.split(' ')[0],
      time: new Date().toLocaleTimeString('en-IN', { hour: '2-digit', minute: '2-digit' }),
    };
    set((s) => ({ pettyExpenses: [newExp, ...s.pettyExpenses] }));
    managerApi.addExpense({
      category: category || 'General',
      description: paidTo ? `${description} (${paidTo})` : description,
      amount: Number(amount || 0),
    }).then((saved: any) => {
      if (saved?.id) {
        set((s) => ({
          pettyExpenses: s.pettyExpenses.map((e) =>
            e.id === tempId ? { ...e, id: saved.id, voucherNumber: saved.id } : e
          ),
        }));
      }
    }).catch(() => {});
  },
  
  updateStaffStatus: (id, status) => set((s) => ({
    staffRoster: s.staffRoster.map((st) => (st.id === id ? { ...st, status } : st)),
  })),
  reconcileStaffCash: async (id, amountHandedOver) => {
    const existing = get().staffRoster.find((st) => st.id === id);
    const prevHandedOver = existing?.cashHandedOver || 0;
    const delta = existing ? Math.max(0, amountHandedOver - prevHandedOver) : amountHandedOver;
    if (delta <= 0) return true;
    try {
      const saved: any = await managerApi.cashHandover(id, delta);
      const nextHandedOver = saved?.cashHandedOver !== undefined ? Number(saved.cashHandedOver) : amountHandedOver;
      set((s) => ({
        staffRoster: s.staffRoster.map((st) =>
          st.id === id ? { ...st, cashHandedOver: nextHandedOver } : st
        ),
      }));
      return true;
    } catch {
      return false;
    }
  },
  payStaffTip: async (id, amount) => {
    if (!amount || amount <= 0) return false;
    try {
      const saved: any = await managerApi.payTip(id, amount);
      set((s) => ({
        staffRoster: s.staffRoster.map((st) =>
          st.id === id
            ? {
                ...st,
                tipsPaid: saved?.tipsPaid !== undefined ? Number(saved.tipsPaid) : (st.tipsPaid || 0) + amount,
              }
            : st
        ),
      }));
      return true;
    } catch {
      return false;
    }
  },
  recordStaffCashCollection: (staffNameOrSection, amount) => {
    if (!amount || amount <= 0) return;
    set((s) => {
      const normInput = (staffNameOrSection || '').trim().toLowerCase();
      // Match by staff name, or assigned section, or default to first active floor captain
      let targetIndex = s.staffRoster.findIndex(
        (st) =>
          st.name.toLowerCase().includes(normInput) ||
          normInput.includes(st.name.toLowerCase()) ||
          st.assignedSection.toLowerCase().includes(normInput) ||
          normInput.includes(st.assignedSection.toLowerCase())
      );
      if (!normInput || targetIndex === -1) {
        return s;
      }

      return {
        staffRoster: s.staffRoster.map((st, idx) =>
          idx === targetIndex
            ? { ...st, cashCollected: (st.cashCollected || 0) + Math.round(amount) }
            : st
        ),
      };
    });
  },
  
  toggleHardwareStatus: (id) => {
    set((s) => ({
      hardwareDevices: s.hardwareDevices.map((h) => (h.id === id ? { ...h, status: h.status === 'ONLINE' ? 'WARNING' : 'ONLINE' } : h)),
    }));
    managerApi.pingHardware(id).then((saved: any) => {
      if (saved?.status) {
        set((s) => ({
          hardwareDevices: s.hardwareDevices.map((h) => (h.id === id ? { ...h, status: saved.status } : h)),
        }));
      }
    }).catch(() => {});
  },
  
  togglePromo: (id) => {
    set((s) => ({
      promos: s.promos.map((p) => (p.id === id ? { ...p, isActive: !p.isActive } : p)),
    }));
    managerApi.togglePromo(id).catch(() => {});
  },
  
  addPromo: (promo) => {
    const tempId = `pr-${Date.now()}`;
    set((s) => ({
      promos: [
        {
          ...promo,
          id: tempId,
        },
        ...s.promos,
      ],
    }));
    const rawPromo: any = promo;
    const isPercent = (rawPromo.discountPercent ?? 0) > 0 || rawPromo.discountType === 'PERCENT';
    managerApi.createPromo({
      code: rawPromo.code || `PROMO${Date.now().toString().slice(-4)}`,
      title: rawPromo.title || rawPromo.description || rawPromo.code || 'Store Offer',
      discountType: isPercent ? 'PERCENT' : 'FLAT',
      discountValue: Number(rawPromo.discountPercent ?? rawPromo.discountValue ?? 10),
      minOrderAmount: Number(rawPromo.minOrder ?? rawPromo.minBillAmount ?? 0),
    }).then((saved: any) => {
      if (saved?.id) {
        set((s) => ({
          promos: s.promos.map((p) => (p.id === tempId ? { ...p, id: saved.id } : p)),
        }));
      }
    }).catch(() => {});
  },
}));
