import { create } from 'zustand';
import {
  ScreenId,
  MenuItem,
  CartItem,
  OrderStage,
  IndividualItemTracking,
  PaymentDetails,
  WaiterPingType,
} from '../types/customer';
import { INITIAL_MENU_ITEMS } from '../data/menuItems';
import { useSharedBridge, SettledBillSnapshot } from './useSharedBridge';
import { computeBillTotals } from '../lib/pricing';

interface CustomerStoreState {
  currentScreen: ScreenId;
  previousScreen: ScreenId;
  viewMode: 'single' | 'all';
  guestName: string;
  tableNumber: string;
  sessionId: string | null;
  setSessionId: (id: string | null) => void;
  seatNumber: number;
  venueName: string;
  selectedDetailItem: MenuItem;
  cart: CartItem[];
  orderStage: OrderStage;
  itemTracking: IndividualItemTracking[];
  payment: PaymentDetails;
  waiterNotification: { active: boolean; type: string; message: string; attended?: boolean; attendedAt?: number } | null;
  isSettled: boolean;
  orderPlacedAt: number;

  // Actions
  setCurrentScreen: (screen: ScreenId) => void;
  navigateTo: (screen: ScreenId) => void;
  setViewMode: (mode: 'single' | 'all') => void;
  setGuestName: (name: string) => void;
  setTableNumber: (table: string) => void;
  setSeatNumber: (seat: number) => void;
  setSelectedDetailItem: (item: MenuItem) => void;
  addToCart: (
    item: MenuItem,
    selectedOption?: string,
    selectedAddOns?: string[],
    quantity?: number
  ) => void;
  updateCartQuantity: (cartItemId: string, delta: number) => void;
  removeCartItem: (cartItemId: string) => void;
  orderSeparately: (cartItemId: string) => void;
  placeAllOrders: () => void;
  rollBackUnplacedOrders: () => void;
  setOrderStage: (stage: OrderStage) => void;
  setItemTracking: (items: IndividualItemTracking[]) => void;
  updateTip: (tip: number) => void;
  setSplitMode: (mode: 'NONE' | 'ITEMS' | 'PERSONS', count?: number) => void;
  setPaymentMethod: (method: 'UPI' | 'CARD' | 'NET_BANKING' | 'CASH' | 'RAZORPAY') => void;
  toggleRedeemPoints: () => void;
  confirmAndPay: (overrideTxnId?: string, alreadyRecordedOnServer?: boolean) => void;
  pingWaiter: (type: WaiterPingType, customMsg?: string) => void;
  setWaiterAttended: (pingType?: string, message?: string) => void;
  handleBillSettledByWaiter: (snapshot: SettledBillSnapshot) => void;
  syncWithActiveSession: (tableNumber: string, seatNumber: number) => void;
  dismissWaiterNotification: () => void;
  resetSession: () => void;
}

// Calculate payment details dynamically based on items currently in cart
let __sharedAudioCtx: AudioContext | null = null;
let __waiterNoticeTimer: ReturnType<typeof setTimeout> | null = null;

const calculatePaymentTotals = (
  cart: CartItem[],
  prevPayment: PaymentDetails
): PaymentDetails => {
  const subtotal = cart.length > 0 ? cart.reduce((s, i) => s + i.totalPrice, 0) : 0;
  const discount = prevPayment.redeemPoints ? Math.min(50, subtotal) : 0;
  const tip = subtotal > 0 ? prevPayment.tipAmount : 0;
  const totals = computeBillTotals(subtotal, discount, tip);

  return {
    ...prevPayment,
    subtotal: totals.subtotal,
    tax: totals.tax,
    tipAmount: totals.tip,
    discount: totals.discount,
    totalAmount: totals.grandTotal,
  };
};

const initialEmptyPayment: PaymentDetails = {
  subtotal: 0,
  tax: 0,
  tipAmount: 0,
  discount: 0,
  totalAmount: 0,
  splitMode: 'NONE',
  paymentMethod: 'UPI',
  redeemPoints: false,
  pointsAvailable: 250,
  pointsRedeemed: 0,
  transactionId: '',
};

export const useCustomerStore = create<CustomerStoreState>((set) => ({
  currentScreen: 1,
  previousScreen: 1,
  viewMode: 'single',
  guestName: '',
  tableNumber: 'T-01',
  sessionId: null,
  setSessionId: (id) => set({ sessionId: id }),
  seatNumber: 1,
  venueName: 'Nelja Grand',
  selectedDetailItem: INITIAL_MENU_ITEMS[0],
  cart: [],
  orderStage: 'PLACED',
  itemTracking: [],
  payment: initialEmptyPayment,
  waiterNotification: null,
  isSettled: false,
  orderPlacedAt: 0,

  setCurrentScreen: (screen) =>
    set((state) => ({
      previousScreen: state.currentScreen,
      currentScreen: screen,
    })),

  navigateTo: (screen) =>
    set((state) => ({
      previousScreen: state.currentScreen,
      currentScreen: screen,
    })),

  setViewMode: (mode) => set({ viewMode: mode }),
  setGuestName: (guestName) => set({ guestName }),
  setTableNumber: (tableNumber) => set({ tableNumber }),
  setSeatNumber: (seatNumber) => set({ seatNumber }),
  setSelectedDetailItem: (selectedDetailItem) => set({ selectedDetailItem }),

  addToCart: (
    item,
    selectedOption = item.optionsGroup1?.choices?.[0],
    selectedAddOns = [],
    quantity = 1
  ) => {
    let unitPrice = item.price;
    selectedAddOns.forEach((addonName) => {
      const found = item.optionsGroup2?.addOns?.find((a) => a.name === addonName);
      if (found) unitPrice += found.extraPrice;
    });

    set((state) => {
      const existingIndex = state.cart.findIndex(
        (ci) =>
          !ci.isOrdered &&
          ci.menuItem.id === item.id &&
          ci.selectedOption === selectedOption &&
          JSON.stringify([...ci.selectedAddOns].sort()) ===
            JSON.stringify([...selectedAddOns].sort())
      );

      let newCart: CartItem[];
      if (existingIndex > -1) {
        newCart = state.cart.map((ci, idx) => {
          if (idx === existingIndex) {
            const newQty = ci.quantity + quantity;
            return {
              ...ci,
              quantity: newQty,
              totalPrice: newQty * unitPrice,
            };
          }
          return ci;
        });
      } else {
        const newCartItem: CartItem = {
          cartItemId: 'c-' + Date.now() + '-' + Math.random().toString(36).substring(2, 6),
          menuItem: item,
          selectedOption,
          selectedAddOns,
          quantity,
          totalPrice: unitPrice * quantity,
          prepMode: item.prepMode,
          seatNumber: state.seatNumber || 1,
        };
        newCart = [...state.cart, newCartItem];
      }

      return {
        cart: newCart,
        payment: calculatePaymentTotals(newCart, state.payment),
      };
    });
  },

  updateCartQuantity: (cartItemId, delta) => {
    set((state) => {
      const targetItem = state.cart.find((ci) => ci.cartItemId === cartItemId);
      if (!targetItem) return state;

      // If item was already sent to kitchen
      if (targetItem.isOrdered) {
        if (delta > 0) {
          // Add incremental quantity as an unplaced draft item
          const unitPrice = targetItem.totalPrice / targetItem.quantity;
          const unplacedIndex = state.cart.findIndex(
            (ci) =>
              !ci.isOrdered &&
              ci.menuItem.id === targetItem.menuItem.id &&
              ci.selectedOption === targetItem.selectedOption &&
              JSON.stringify([...ci.selectedAddOns].sort()) ===
                JSON.stringify([...targetItem.selectedAddOns].sort())
          );

          let newCart: CartItem[];
          if (unplacedIndex > -1) {
            newCart = state.cart.map((ci, idx) => {
              if (idx === unplacedIndex) {
                const newQty = ci.quantity + delta;
                return {
                  ...ci,
                  quantity: newQty,
                  totalPrice: newQty * unitPrice,
                };
              }
              return ci;
            });
          } else {
            const incrementalCartItem: CartItem = {
              cartItemId: 'c-' + Date.now() + '-' + Math.random().toString(36).substring(2, 6),
              menuItem: targetItem.menuItem,
              selectedOption: targetItem.selectedOption,
              selectedAddOns: targetItem.selectedAddOns,
              quantity: delta,
              totalPrice: unitPrice * delta,
              prepMode: targetItem.prepMode,
              seatNumber: state.seatNumber || 1,
              isOrdered: false,
            };
            newCart = [...state.cart, incrementalCartItem];
          }

          return {
            cart: newCart,
            payment: calculatePaymentTotals(newCart, state.payment),
          };
        } else {
          // Cannot reduce items that are already placed/cooking in kitchen
          return state;
        }
      }

      // Normal unplaced item quantity update
      const newCart = state.cart
        .map((ci) => {
          if (ci.cartItemId === cartItemId) {
            const newQty = ci.quantity + delta;
            if (newQty <= 0) return null;
            const singleUnitPrice = ci.totalPrice / ci.quantity;
            return {
              ...ci,
              quantity: newQty,
              totalPrice: singleUnitPrice * newQty,
            };
          }
          return ci;
        })
        .filter(Boolean) as CartItem[];

      return {
        cart: newCart,
        payment: calculatePaymentTotals(newCart, state.payment),
      };
    });
  },

  removeCartItem: (cartItemId) => {
    set((state) => {
      const newCart = state.cart.filter((ci) => ci.cartItemId !== cartItemId);
      return {
        cart: newCart,
        payment: calculatePaymentTotals(newCart, state.payment),
      };
    });
  },

  orderSeparately: (cartItemId) => {
    set((state) => {
      const item = state.cart.find((c) => c.cartItemId === cartItemId);
      if (!item) return state;
      const trackingEntry: IndividualItemTracking = {
        id: 'sep-' + Date.now(),
        name: item.menuItem.name,
        prepMode: item.prepMode,
        status: 'Sent to Kitchen Separately',
        stage: 'PLACED',
      };
      return {
        itemTracking: [...state.itemTracking, trackingEntry],
      };
    });
  },

  placeAllOrders: () => {
    set((state) => {
      const newlyAddedItems = state.cart.filter((c) => !c.isOrdered);
      if (newlyAddedItems.length === 0) {
        return { currentScreen: 5 };
      }

      // Read seat from URL params or state
      const params = typeof window !== 'undefined'
        ? new URLSearchParams(window.location.search)
        : new URLSearchParams();
      const seatNumber = (state.seatNumber && state.seatNumber > 0)
        ? state.seatNumber
        : (parseInt(params.get('seat') || '1', 10) || 1);
      const rawTable = state.tableNumber || params.get('table') || 'T-01';
      let tableId = rawTable.trim().toUpperCase();
      const match = tableId.match(/^T-?(\d+)$/);
      if (match) {
        tableId = `T-${String(parseInt(match[1], 10)).padStart(2, '0')}`;
      }

      // Build a stable ticket ID
      const ts = Date.now();
      const tblTag = tableId.replace('-', '');
      const ticketId = `KDS-${tblTag}-${ts}-001`;

      // Push order once through the shared bridge (optimistic update + /api/orders/create + broadcast)
      try {
        const bridge = useSharedBridge.getState();
        bridge.clearSettledBill(tableId, seatNumber);
        bridge.customerPlacesOrder(
          tableId,
          state.guestName || `Guest (Chair ${seatNumber})`,
          seatNumber,
          newlyAddedItems.map((c) => ({
            item: c.menuItem,
            selectedOption: c.selectedOption,
            addOns: c.selectedAddOns,
          totalPrice: c.totalPrice,
            quantity: c.quantity,
          }))
        );
      } catch (err) {
        console.error('[placeAllOrders] bridge order error:', err);
      }

      const nowTs = Date.now();
      const newTracking: IndividualItemTracking[] = newlyAddedItems.map((c) => ({
        id: 'track-' + c.cartItemId,
        name: `${c.menuItem.name} × ${c.quantity}`,
        prepMode: c.prepMode,
        status: 'In Preparation',
        stage: 'PREP' as OrderStage,
      }));

      const updatedCart = state.cart.map((c) => ({
        ...c,
        isOrdered: true,
        seatNumber: c.seatNumber || seatNumber,
      }));

      return {
        cart: updatedCart,
        tableNumber: tableId,
        seatNumber,
        itemTracking: [...state.itemTracking, ...newTracking],
        orderStage: 'PLACED',
        previousScreen: state.currentScreen,
        currentScreen: 5,
        isSettled: false,
        payment: state.payment,
        waiterNotification: null,
        orderPlacedAt: nowTs,
      };
    });
  },

  setOrderStage: (orderStage) => set({ orderStage }),
  setItemTracking: (itemTracking) => set({ itemTracking }),

  updateTip: (tip) => {
    set((state) => {
      const safeTip = Math.max(0, Math.round(tip || 0));
      const totals = computeBillTotals(state.payment.subtotal, state.payment.discount, safeTip);
      const updatedPayment: PaymentDetails = {
        ...state.payment,
        tax: totals.tax,
        tipAmount: totals.tip,
        totalAmount: totals.grandTotal,
      };
      return { payment: updatedPayment };
    });
  },

  setSplitMode: (mode, count = 2) => {
    set((state) => ({
      payment: {
        ...state.payment,
        splitMode: mode,
        splitCount: count,
      },
    }));
  },

  setPaymentMethod: (method) => {
    set((state) => ({
      payment: {
        ...state.payment,
        paymentMethod: method,
      },
    }));
  },

  toggleRedeemPoints: () => {
    set((state) => {
      const willRedeem = !state.payment.redeemPoints;
      const discount = willRedeem ? Math.min(50, state.payment.subtotal) : 0;
      const pointsRedeemed = willRedeem ? 100 : 0;
      const totals = computeBillTotals(state.payment.subtotal, discount, state.payment.tipAmount);
      const updatedPayment: PaymentDetails = {
        ...state.payment,
        redeemPoints: willRedeem,
        discount: totals.discount,
        tax: totals.tax,
        pointsRedeemed,
        totalAmount: totals.grandTotal,
      };
      return { payment: updatedPayment };
    });
  },

  confirmAndPay: (overrideTxnId, alreadyRecordedOnServer = false) => {
    const txnId = overrideTxnId || ('#TXN-' + Math.floor(100000 + Math.random() * 900000));
    set((state) => {
      const bridge = useSharedBridge.getState();
      if (!alreadyRecordedOnServer) {
        bridge.waiterRecordsPayment(state.tableNumber, state.payment.paymentMethod, state.payment.totalAmount, state.seatNumber);
      } else {
        bridge.waiterClearsChairAfterPayment(state.tableNumber, state.seatNumber);
      }

      return {
        previousScreen: state.currentScreen,
        currentScreen: 8,
        isSettled: true,
        payment: {
          ...state.payment,
          transactionId: txnId,
          invoiceNumber: overrideTxnId || state.payment.invoiceNumber,
        },
      };
    });
  },

  pingWaiter: (type, customMsg = '') => {
    set((state) => {
      const seat = state.seatNumber || 1;
      const guest = state.guestName || `Guest (Chair ${seat})`;
      const defaultMsg =
        type === 'PAYMENT'
          ? `Customer requested bill settlement at Table ${state.tableNumber} (Chair ${seat})`
          : type === 'WATER'
          ? `Drinking water requested for Table ${state.tableNumber} (Chair ${seat})`
          : type === 'TISSUE'
          ? `Extra tissues requested for Table ${state.tableNumber} (Chair ${seat})`
          : type === 'CUTLERY'
          ? `Cutlery / plates requested for Table ${state.tableNumber} (Chair ${seat})`
          : type === 'TABLE CLEAN'
          ? `Table cleaning requested for Table ${state.tableNumber}`
          : `Floor assistance requested at Table ${state.tableNumber} (Chair ${seat})`;
      const message = customMsg && customMsg.trim() ? customMsg.trim() : defaultMsg;

      const bridge = useSharedBridge.getState();
      bridge.customerPingsWaiter(
        state.tableNumber,
        type,
        guest,
        message,
        seat
      );
      return {
        waiterNotification: { active: true, type, message },
      };
    });
  },

  setWaiterAttended: (pingType, message) => {
    if (typeof window !== 'undefined') {
      try {
        const AudioCtx = window.AudioContext || (window as any).webkitAudioContext;
        if (AudioCtx) {
          if (!__sharedAudioCtx || __sharedAudioCtx.state === 'closed') {
            __sharedAudioCtx = new AudioCtx();
          }
          const ctx = __sharedAudioCtx;
          if (ctx.state === 'suspended') void ctx.resume().catch(() => {});
          const osc = ctx.createOscillator();
          const gain = ctx.createGain();
          osc.type = 'sine';
          osc.frequency.setValueAtTime(523.25, ctx.currentTime);
          osc.frequency.exponentialRampToValueAtTime(659.25, ctx.currentTime + 0.15);
          gain.gain.setValueAtTime(0.3, ctx.currentTime);
          gain.gain.exponentialRampToValueAtTime(0.001, ctx.currentTime + 0.4);
          osc.connect(gain);
          gain.connect(ctx.destination);
          osc.start();
          osc.stop(ctx.currentTime + 0.4);
        }
      } catch {}
    }

    set({
      waiterNotification: {
        active: true,
        attended: true,
        type: pingType || 'CALL',
        message: message || 'Your Floor Captain has attended to your request.',
        attendedAt: Date.now(),
      },
    });

    if (__waiterNoticeTimer) clearTimeout(__waiterNoticeTimer);
    __waiterNoticeTimer = setTimeout(() => {
      const cur = useCustomerStore.getState().waiterNotification;
      if (cur?.attended) {
        useCustomerStore.getState().dismissWaiterNotification();
      }
    }, 6000);
  },

  handleBillSettledByWaiter: (snapshot) => {
    set((state) => {
      // Transition immediately to Screen 8, skipping Screen 6 and 7
      const convertedCart: CartItem[] = (snapshot.items || []).map((it) => ({
        cartItemId: it.id || `settled-${Date.now()}-${Math.random()}`,
        menuItem: {
          id: it.id,
          name: it.name,
          price: it.price || 0,
          category: 'Authentic Donne',
          description: '',
          imagePlaceholder: '',
          prepMode: 'Military Dum Handi',
          optionsGroup1: { title: '', choices: [] },
          optionsGroup2: { title: '', addOns: [] },
        },
        selectedOption: it.options || '',
        selectedAddOns: it.addOns || [],
        quantity: it.quantity || 1,
        totalPrice: it.totalPrice || (it.price || 0) * (it.quantity || 1),
        prepMode: 'Military Dum Handi',
        isOrdered: true,
        seatNumber: it.seatNumber || state.seatNumber,
      }));

      const snapshotDiscount =
        typeof snapshot.discount === 'number' && snapshot.discount >= 0
          ? snapshot.discount
          : (state.payment.discount > 0
              ? state.payment.discount
              : Math.max(0, (snapshot.subtotal + snapshot.totalTax) - snapshot.grandTotal));

      const snapshotTip =
        typeof snapshot.tipAmount === 'number' && snapshot.tipAmount >= 0
          ? snapshot.tipAmount
          : (state.payment.tipAmount > 0
              ? state.payment.tipAmount
              : Math.max(0, snapshot.grandTotal - (snapshot.subtotal + snapshot.totalTax - snapshotDiscount)));

      const derivedMethod: PaymentDetails['paymentMethod'] =
        snapshot.method === 'CASH'
          ? 'CASH'
          : snapshot.method === 'UPI' || snapshot.method === 'RAZORPAY' || snapshot.method === 'CARD' || snapshot.method === 'NET_BANKING'
            ? (snapshot.method as any)
            : (state.payment.paymentMethod || 'UPI');

      const newPayment: PaymentDetails = {
        ...state.payment,
        subtotal: snapshot.subtotal,
        tax: snapshot.totalTax,
        tipAmount: snapshotTip,
        discount: snapshotDiscount,
        totalAmount: snapshot.grandTotal,
        paymentMethod: derivedMethod,
        transactionId: snapshot.invoiceNumber,
        invoiceNumber: snapshot.invoiceNumber,
        settledItems: snapshot.items,
      };

      return {
        previousScreen: state.currentScreen,
        currentScreen: 8, // Directly navigate to Screen 8!
        cart: convertedCart.length > 0 ? convertedCart : state.cart,
        payment: newPayment,
        orderStage: 'SERVED',
        waiterNotification: null,
        isSettled: true,
      };
    });
  },

  syncWithActiveSession: (tableNumber: string, seatNumber: number) => {
    const cleanNum = (s: string) => (s || '').replace(/^(TABLE\s*|T-?)/i, '').trim();
    const targetTableNum = cleanNum(tableNumber);
    const normTable = `T-${String(parseInt(targetTableNum, 10) || 1).padStart(2, '0')}`;
    const bridge = useSharedBridge.getState();
    // Guard against mount-time wipe before backend bridge hydration completes (A6-N001)
    if (!bridge.tables || bridge.tables.length === 0) {
      return;
    }
    const currentTbl = bridge.tables.find((t) => cleanNum(t.number) === targetTableNum);

    // Tickets strictly for THIS chair (exclude only settled/COMPLETED tickets)
    const myTickets = bridge.kdsTickets.filter(
      (tk) => cleanNum(tk.tableNumber) === targetTableNum && tk.status !== 'COMPLETED'
    );
    const seatActiveItems = (currentTbl?.activeItems || []).filter(
      (ai) => {
        const itemSeat = ai.seatNumber !== undefined && ai.seatNumber !== null
          ? Number(ai.seatNumber)
          : (ai as any).seat_number !== undefined && (ai as any).seat_number !== null
          ? Number((ai as any).seat_number)
          : 1;
        return itemSeat === seatNumber;
      }
    );
    const seatTickets = myTickets.filter((tk) => {
      const tkSeat = tk.seatNumber !== undefined && tk.seatNumber !== null ? Number(tk.seatNumber) : 1;
      return tkSeat === seatNumber || tk.items.some((i) => {
        const iSeat = i.seatNumber !== undefined && i.seatNumber !== null
          ? Number(i.seatNumber)
          : (i as any).seat_number !== undefined && (i as any).seat_number !== null
          ? Number((i as any).seat_number)
          : tkSeat;
        return iSeat === seatNumber;
      });
    });

    const hasActiveOrders = Boolean(
      seatActiveItems.length > 0 ||
      seatTickets.length > 0
    );

    if (!hasActiveOrders) {
      // Check if diner has an unplaced draft cart saved locally
      let hasUnplacedDraft = false;
      let draftCart: CartItem[] = [];
      let draftPayment: PaymentDetails | null = null;
      let draftScreen: ScreenId = 1;

      if (typeof window !== 'undefined') {
        try {
          const scopedKey = `thoogudeepa_customer_session_${normTable}_s${seatNumber}`;
          const saved = localStorage.getItem(scopedKey);
          if (saved) {
            const parsed = JSON.parse(saved);
            if (!parsed.isSettled && parsed.currentScreen !== 8 && Array.isArray(parsed.cart)) {
              const draftItems = parsed.cart.filter((ci: any) => !ci.isOrdered);
              if (draftItems.length > 0) {
                hasUnplacedDraft = true;
                draftCart = draftItems;
                draftPayment = parsed.payment || null;
                draftScreen = (parsed.currentScreen && parsed.currentScreen <= 4 ? parsed.currentScreen : 2) as ScreenId;
              }
            }
          }
        } catch {}
      }

      if (hasUnplacedDraft) {
        set((state) => ({
          cart: draftCart,
          currentScreen: draftScreen,
          previousScreen: 1,
          tableNumber: normTable,
          seatNumber,
          isSettled: false,
          orderStage: 'PLACED',
          itemTracking: [],
          waiterNotification: null,
          payment: draftPayment || calculatePaymentTotals(draftCart, state.payment),
        }));
        return;
      }

      // Chair is vacant or already cleared/settled. Reset session cleanly for fresh scanning.
      if (typeof window !== 'undefined') {
        try {
          localStorage.removeItem(`thoogudeepa_customer_session_${normTable}_s${seatNumber}`);
          localStorage.removeItem('thoogudeepa_customer_session_v1');
        } catch {}
      }
      set({
        currentScreen: 1,
        previousScreen: 1,
        cart: [],
        orderStage: 'PLACED',
        itemTracking: [],
        payment: initialEmptyPayment,
        waiterNotification: null,
        isSettled: false,
        orderPlacedAt: 0,
        tableNumber: normTable,
        seatNumber,
      });
      return;
    }

    // Chair has active unpaid orders!
    // Extract real dishes from KDS tickets or table activeItems strictly for THIS chair
    const ticketItems = seatTickets.flatMap((tk) => {
      const tkSeat = tk.seatNumber !== undefined && tk.seatNumber !== null ? Number(tk.seatNumber) : 1;
      return (tk.items || [])
        .filter((it) => {
          const itemSeat = it.seatNumber !== undefined && it.seatNumber !== null
            ? Number(it.seatNumber)
            : (it as any).seat_number !== undefined && (it as any).seat_number !== null
            ? Number((it as any).seat_number)
            : tkSeat;
          return itemSeat === seatNumber;
        })
        .map((it) => ({
          ...it,
          ticketId: tk.id,
        }));
    });

    const activeList = ticketItems.length > 0 ? ticketItems : seatActiveItems;

    if (activeList.length > 0) {
      const restoredCart: CartItem[] = activeList.map((it: any, idx: number) => {
        const foundMenu = INITIAL_MENU_ITEMS.find(
          (m) => m.name.toLowerCase().trim() === (it.name || '').toLowerCase().trim()
        ) || {
          id: `item-${idx}`,
          name: it.name,
          price: it.price || 0,
          category: 'Authentic Donne',
          description: '',
          imagePlaceholder: '',
          prepMode: it.prepMode || 'Military Dum Handi',
          optionsGroup1: { title: '', choices: [] },
          optionsGroup2: { title: '', addOns: [] },
        };

        const unitPrice = it.price || foundMenu.price || 0;
        const qty = it.quantity || 1;
        return {
          cartItemId: it.id || `active-${idx}-${Date.now()}`,
          menuItem: foundMenu,
          selectedOption: it.options || '',
          selectedAddOns: it.addOns || [],
          quantity: qty,
          totalPrice: unitPrice * qty,
          prepMode: it.prepMode || foundMenu.prepMode || 'Military Dum Handi',
          isOrdered: true,
          seatNumber: seatNumber,
        };
      });

      const restoredTracking: IndividualItemTracking[] = activeList.map((it: any, idx: number) => {
        const stg: OrderStage =
          it.stage === 'SERVED' || it.status === 'Served'
            ? 'SERVED'
            : it.stage === 'READY' || it.stage === 'PLATED' || it.status === 'Ready'
            ? 'PLATED'
            : it.stage === 'PREP' || it.status === 'Cooking'
            ? 'PREP'
            : it.stage === 'RECEIVED' || it.status === 'Received'
            ? 'RECEIVED'
            : 'PLACED';

        return {
          id: it.id || `track-${idx}`,
          name: `${it.name} × ${it.quantity || 1}`,
          prepMode: it.prepMode || 'Military Dum Handi',
          status:
            stg === 'SERVED'
              ? 'Delivered to Table'
              : stg === 'PLATED'
              ? 'Plated & Ready for Service'
              : stg === 'PREP'
              ? 'In Kitchen Preparation'
              : stg === 'RECEIVED'
              ? 'Order Received by Kitchen'
              : 'Order Placed',
          stage: stg,
        };
      });

      let localDrafts: CartItem[] = [];
      if (typeof window !== 'undefined') {
        try {
          const saved = localStorage.getItem(`thoogudeepa_customer_session_${normTable}_s${seatNumber}`);
          if (saved) {
            const parsed = JSON.parse(saved);
            if (!parsed.isSettled && parsed.currentScreen !== 8 && Array.isArray(parsed.cart)) {
              localDrafts = parsed.cart.filter((ci: any) => !ci.isOrdered);
            }
          }
        } catch {}
      }

      const combinedCart = [...restoredCart, ...localDrafts];
      const subtotal = combinedCart.reduce((s, c) => s + c.totalPrice, 0);
      const totals = computeBillTotals(subtotal, 0, 0);
      const tax = totals.tax;
      const totalAmount = totals.grandTotal;

      const allServed = restoredTracking.every((t) => t.stage === 'SERVED');
      const orderStage: OrderStage = allServed ? 'SERVED' : 'PREP';

      set((state) => {
        const nextScreen = state.currentScreen === 8 ? 5 : (state.currentScreen <= 4 ? 5 : state.currentScreen);
        return {
          cart: combinedCart,
          itemTracking: restoredTracking,
          orderStage,
          currentScreen: nextScreen,
          tableNumber: normTable,
          seatNumber,
          isSettled: false,
          payment: {
            ...initialEmptyPayment,
            subtotal,
            tax,
            totalAmount,
          },
        };
      });
    }
  },

  rollBackUnplacedOrders: () => {
    set((state) => {
      const bridge = useSharedBridge.getState();
      const currentChair = state.seatNumber || 1;
      const confirmedTickets = bridge.kdsTickets.filter(
        (tk) => tk.tableNumber === state.tableNumber &&
                (tk.seatNumber === currentChair || tk.items?.some((i) => i.seatNumber === currentChair))
      );
      const hasConfirmedOrders = confirmedTickets.length > 0;

      const resetCart = state.cart.map((c) => {
        const inConfirmed = confirmedTickets.some((tk) =>
          tk.items?.some((it) => it.name === c.menuItem.name)
        );
        return {
          ...c,
          isOrdered: inConfirmed,
        };
      });

      return {
        cart: resetCart,
        currentScreen: hasConfirmedOrders ? 5 : 4,
        orderStage: 'PLACED' as OrderStage,
      };
    });
  },

  dismissWaiterNotification: () => {
    set({ waiterNotification: null });
  },

  resetSession: () => {
    if (typeof window !== 'undefined') {
      try {
        const st = useCustomerStore.getState();
        localStorage.removeItem('thoogudeepa_customer_session_v1');
        localStorage.removeItem(`thoogudeepa_customer_session_${st.tableNumber}_s${st.seatNumber}`);
      } catch {}
    }
    set({
      currentScreen: 1,
      previousScreen: 1,
      guestName: '',
      cart: [],
      orderStage: 'PLACED',
      itemTracking: [],
      payment: initialEmptyPayment,
      waiterNotification: null,
      isSettled: false,
      sessionId: null,
      orderPlacedAt: 0,
    });
  },
}));

if (typeof window !== 'undefined') {
  let __saveTimer: ReturnType<typeof setTimeout> | null = null;
useCustomerStore.subscribe((state) => {
  if (__saveTimer) clearTimeout(__saveTimer);
  __saveTimer = setTimeout(() => {
    try {
      // Only persist if there is an active unplaced/in-progress order for a known table+seat.
      // Never write to the global _v1 key — that caused cross-seat contamination.
      const hasTable = Boolean(state.tableNumber);
      const hasSeat = state.seatNumber && state.seatNumber > 0;
      const hasActiveCart = state.cart && state.cart.length > 0;
      // Don't persist the settled confirmation screen (screen 8) — next QR scan must be fresh
      const isConfirmationScreen = state.currentScreen === 8 || state.isSettled;

      if (hasTable && hasSeat && (hasActiveCart || state.currentScreen > 1) && !isConfirmationScreen) {
        const payload = JSON.stringify({
          cart: state.cart,
          currentScreen: state.currentScreen,
          tableNumber: state.tableNumber,
          seatNumber: state.seatNumber,
          guestName: state.guestName,
          orderStage: state.orderStage,
          itemTracking: state.itemTracking,
          payment: state.payment,
          orderPlacedAt: state.orderPlacedAt,
          sessionId: state.sessionId,
        });
        localStorage.setItem(
          `thoogudeepa_customer_session_${state.tableNumber}_s${state.seatNumber}`,
          payload
        );
      } else if (isConfirmationScreen && hasTable && hasSeat) {
        // Payment confirmed — wipe the scoped session so next scan starts fresh
        localStorage.removeItem(
          `thoogudeepa_customer_session_${state.tableNumber}_s${state.seatNumber}`
        );
        localStorage.removeItem('thoogudeepa_customer_session_v1');
      }
    } catch {}
    }, 50);
});

  window.addEventListener('waiterPingAttended', (event: any) => {
    try {
      const p = event.detail;
      const curStore = useCustomerStore.getState();
      const cleanNum = (s?: string) => (s || '').replace(/^(TABLE\s*|T-?)/i, '').trim();
      const isMatch =
        cleanNum(curStore.tableNumber) === cleanNum(p?.tableNumber) &&
        (!p?.seatNumber || curStore.seatNumber === p.seatNumber);
      if (isMatch) {
        curStore.setWaiterAttended(p?.type, p?.message);
      }
    } catch {}
  });
}

