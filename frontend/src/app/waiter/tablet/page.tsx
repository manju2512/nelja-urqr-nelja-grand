"use client";

import React, { useState, useEffect, useRef, useCallback } from "react";
import { useSharedBridge } from "../../../store/useSharedBridge";
import { useWaiterStore } from "../../../store/useWaiterStore";
import {
  Bell,
  TrendingUp,
  Search,
  X,
  CheckCircle2,
  ChevronRight,
  LogOut,
  Users,
  ChefHat,
} from "lucide-react";
import { AnimatePresence, motion } from "framer-motion";

// Tablet components
import { TabletLoginPage } from "../../../components/waiter-tablet/TabletLoginPage";
import { TabletFloorMap, formatSectionName } from "../../../components/waiter-tablet/TabletFloorMap";
import { TabletTableDetail } from "../../../components/waiter-tablet/TabletTableDetail";
import { TabletPaymentPanel } from "../../../components/waiter-tablet/TabletPaymentPanel";
import { Screen2Menu } from "../../../components/customer/Screen2Menu";
import { TabletPingsDrawer } from "../../../components/waiter-tablet/TabletPingsDrawer";
import { TabletPickupDrawer } from "../../../components/waiter-tablet/TabletPickupDrawer";
import { TabletSplitModal } from "../../../components/waiter-tablet/TabletSplitModal";
import { TabletMergeModal } from "../../../components/waiter-tablet/TabletMergeModal";
import { TabletShiftModal } from "../../../components/waiter-tablet/TabletShiftModal";

// ── Tablet frame dimensions (iPad Pro 11" / Air Landscape resolution) ──────────
const TAB_W = 1194;
const TAB_H = 834;

const SECTION_MATCH_MAP: Record<string, string[]> = {
  "Section A": ["Express / Couple Hall", "Section A", "SEC_A"],
  "Section B": ["Main Dining Hall", "Section B", "SEC_B"],
  "Section C": ["Family Section", "Section C", "SEC_C"],
  "Section D": ["Courtyard Garden", "Grand Feast Hall", "Section D", "SEC_D"],
  SEC_A: ["Express / Couple Hall", "Section A", "SEC_A"],
  SEC_B: ["Main Dining Hall", "Section B", "SEC_B"],
  SEC_C: ["Family Section", "Section C", "SEC_C"],
  SEC_D: ["Courtyard Garden", "Grand Feast Hall", "Section D", "SEC_D"],
};

// ── View state machine ─────────────────────────────────────────────────────
type AppView =
  | "login"
  | "floor" // Left: floor grid   | Right: floor summary
  | "table-detail"; // Left: table detail | Right: menu or payment panel

type RightPanelTab = "menu" | "payment";

// ── Seat guests mini-modal ─────────────────────────────────────────────────
function SeatGuestsModal({
  tableNum,
  onClose,
  onSeated,
}: {
  tableNum: string;
  onClose: () => void;
  onSeated: (n: number) => void;
}) {
  const { tables } = useSharedBridge();
  const table = tables.find((t) => t.number === tableNum);
  const [count, setCount] = useState(1);
  return (
    <div className="absolute inset-0 bg-stone-950/50 flex items-center justify-center z-50">
      <motion.div
        initial={{ scale: 0.9, opacity: 0 }}
        animate={{ scale: 1, opacity: 1 }}
        className="bg-white rounded-3xl shadow-2xl p-6 w-80 space-y-4"
      >
        <div className="text-center">
          <p className="font-mono text-[10px] font-black uppercase tracking-widest text-[#9C3D1E]">
            Table Seating
          </p>
          <h3 className="font-black text-stone-900 text-lg mt-0.5">
            Seat Guests — {tableNum}
          </h3>
          <p className="font-mono text-xs text-stone-500 mt-1">
            Table Capacity: {table?.capacity || 4} Guests · {formatSectionName(table?.section || '', table?.number)}
          </p>
        </div>

        <div className="flex items-center justify-center gap-6 py-2">
          <button
            type="button"
            onClick={() => setCount((c) => Math.max(1, c - 1))}
            className="h-12 w-12 rounded-2xl bg-stone-100 hover:bg-stone-200 font-black text-2xl flex items-center justify-center cursor-pointer transition text-stone-700"
          >
            −
          </button>
          <div className="text-center">
            <span className="font-black text-4xl text-stone-900 font-mono">
              {count}
            </span>
            <p className="font-mono text-[9.5px] text-stone-400 font-bold uppercase mt-0.5">
              {count === 1 ? "Guest" : "Guests"}
            </p>
          </div>
          <button
            type="button"
            onClick={() =>
              setCount((c) => Math.min(table?.capacity || 8, c + 1))
            }
            className="h-12 w-12 rounded-2xl bg-stone-100 hover:bg-stone-200 font-black text-2xl flex items-center justify-center cursor-pointer transition text-stone-700"
          >
            +
          </button>
        </div>

        <div className="flex gap-2 pt-2">
          <button
            type="button"
            onClick={onClose}
            className="flex-1 py-3 rounded-2xl border border-stone-200 font-mono font-bold text-xs text-stone-600 cursor-pointer hover:bg-stone-50 transition"
          >
            Cancel
          </button>
          <button
            type="button"
            onClick={() => onSeated(count)}
            className="flex-1 py-3 rounded-2xl bg-[#9C3D1E] hover:bg-[#7d3018] text-white font-mono font-black text-xs cursor-pointer transition shadow-xs"
          >
            Seat {count} Guests
          </button>
        </div>
      </motion.div>
    </div>
  );
}

export default function WaiterTabletPage() {
  const { tables, pings, kdsTickets, shiftStats, waiterSeatsGuests } =
    useSharedBridge();
  const { activeCaptain, setActiveCaptain } = useWaiterStore();

  // ── App state ──────────────────────────────────────────────────────────
  const [view, setView] = useState<AppView>("login");
  const [rightPanelTab, setRightPanelTab] = useState<RightPanelTab>("menu");
  const [selectedTableNum, setSelectedTableNum] = useState<string>(
    tables[0]?.number ?? "T-01",
  );
  const [assignedSection, setAssignedSection] = useState<string>("Section A");
  const [sectionFilter, setSectionFilter] = useState<"MY" | "ALL">("MY");
  const [selectedSection, setSelectedSection] = useState<string>("Section A");
  const [selectedChair, setSelectedChair] = useState<"ALL" | number | string>(
    "ALL",
  );
  const [searchQuery, setSearchQuery] = useState<string>("");

  // Modals & Drawers
  const [callsOpen, setCallsOpen] = useState(false);
  const [pickupOpen, setPickupOpen] = useState(false);
  const [splitOpen, setSplitOpen] = useState(false);
  const [mergeOpen, setMergeOpen] = useState(false);
  const [shiftOpen, setShiftOpen] = useState(false);
  const [seatOpen, setSeatOpen] = useState(false);
  const [confirmVacate, setConfirmVacate] = useState(false);
  const [splitInfo, setSplitInfo] = useState<{
    amount: number;
    label: string;
  } | null>(null);
  const [toast, setToast] = useState<string | null>(null);

  const openCallsDrawer = () => {
    setPickupOpen(false);
    setCallsOpen(true);
  };

  const openKitchenDrawer = () => {
    setCallsOpen(false);
    setPickupOpen(true);
  };

  // Scale-to-fit with tablet margin
  const [scale, setScale] = useState(1);
  const frameRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    const recalc = () => {
      const paddingX = window.innerWidth > 1200 ? 32 : 0;
      const paddingY = window.innerWidth > 1200 ? 32 : 0;
      const availableW = window.innerWidth - paddingX;
      const availableH = window.innerHeight - paddingY;
      const s = Math.min(availableW / TAB_W, availableH / TAB_H, 1);
      setScale(Number(s.toFixed(4)));
    };
    recalc();
    window.addEventListener("resize", recalc);
    return () => window.removeEventListener("resize", recalc);
  }, []);

  const activePings = pings.filter((p) => p.status === "PENDING");
  const readyTickets = kdsTickets.filter((tk) => tk.status === "READY");
  const shiftRevenue = shiftStats?.totalRevenue || 0;

  // Chime + auto-open calls drawer on new customer assistance ping (only when logged in)
  const prevPingRef = useRef(activePings.length);
  useEffect(() => {
    if (view !== "login" && activePings.length > prevPingRef.current) {
      setCallsOpen(true);
      try {
        const Ctx = window.AudioContext || (window as any).webkitAudioContext;
        if (Ctx) {
          const ctx: AudioContext =
            (window as any).__tabletAudioCtx && (window as any).__tabletAudioCtx.state !== 'closed'
              ? (window as any).__tabletAudioCtx
              : ((window as any).__tabletAudioCtx = new Ctx());
          if (ctx.state === 'suspended') void ctx.resume().catch(() => {});
          [0, 0.18].forEach((off) => {
            const o = ctx.createOscillator();
            const g = ctx.createGain();
            o.type = "sine";
            o.frequency.setValueAtTime(880, ctx.currentTime + off);
            g.gain.setValueAtTime(0.18, ctx.currentTime + off);
            g.gain.exponentialRampToValueAtTime(
              0.001,
              ctx.currentTime + off + 0.28,
            );
            o.connect(g);
            g.connect(ctx.destination);
            o.start(ctx.currentTime + off);
            o.stop(ctx.currentTime + off + 0.28);
          });
        }
      } catch {}
    }
    prevPingRef.current = activePings.length;
  }, [activePings.length, view]);

  // Right-edge swipe to open notif drawer (opens calls if calls exist, else kitchen)
  const touchStartX = useRef(0);
  const onTouchStart = useCallback((e: React.TouchEvent) => {
    touchStartX.current = e.touches[0].clientX;
  }, []);
  const onTouchEnd = useCallback(
    (e: React.TouchEvent) => {
      if (view === "login") return;
      const endX = e.changedTouches[0].clientX;
      const dx = touchStartX.current - endX;
      const frameRect = frameRef.current?.getBoundingClientRect();
      const frameRight = frameRect?.right ?? window.innerWidth;
      const frameLeft = frameRect?.left ?? 0;

      // Swipe left from right edge (within 60px of frame right) -> open calls or pickup drawer
      if (touchStartX.current > frameRight - 60 && dx > 40) {
        if (activePings.length > 0) {
          setCallsOpen(true);
        } else {
          setPickupOpen(true);
        }
      }
      // Swipe right from left edge (within 60px of frame left) -> back to floor map
      else if (
        touchStartX.current < frameLeft + 60 &&
        dx < -40 &&
        view === "table-detail"
      ) {
        setView("floor");
        setConfirmVacate(false);
      }
    },
    [activePings.length, view],
  );

  const showToast = (msg: string) => {
    setToast(msg);
    setTimeout(() => setToast(null), 2500);
  };

  // ── Navigation helpers ─────────────────────────────────────────────────
  const selectTable = (num: string) => {
    setSelectedTableNum(num);
    setSelectedChair("ALL");
    setConfirmVacate(false);
    setSplitInfo(null);
    setCallsOpen(false);
    setPickupOpen(false);

    const cleanNum = (s: string) => (s || '').replace(/^(TABLE\s*|T-?)/i, '').trim();
    const hasCustomerPaymentRequest = (pings || []).some(
      (p) =>
        p.status === 'PENDING' &&
        cleanNum(p.tableNumber) === cleanNum(num) &&
        (p.type === 'PAYMENT' || p.type === 'BILL')
    );
    if (hasCustomerPaymentRequest) {
      setRightPanelTab("payment");
    } else {
      setRightPanelTab("menu");
    }
    setView("table-detail");
  };

  const handleLogout = () => {
    setActiveCaptain("");
    setAssignedSection("Section A");
    setSectionFilter("MY");
    setSelectedSection("Section A");
    setSearchQuery("");
    setCallsOpen(false);
    setPickupOpen(false);
    setSplitOpen(false);
    setMergeOpen(false);
    setShiftOpen(false);
    setSeatOpen(false);
    setConfirmVacate(false);
    setView("login");
  };

  const handleLogin = (captainName: string, section?: string) => {
    setActiveCaptain(captainName);
    const sec = section && section !== "ALL" ? section : "ALL";
    setAssignedSection(sec);
    if (sec !== "ALL") {
      setSectionFilter("MY");
      setSelectedSection(sec);
    } else {
      setSectionFilter("ALL");
      setSelectedSection("ALL");
    }
    setView("floor");
    showToast(
      `Welcome ${captainName}! Shift active on ${sec === "ALL" ? "All Sections" : sec}`,
    );
  };

  const handleVacate = () => {
    const currentTbl = useSharedBridge.getState().tables.find((t) => t.number === selectedTableNum);
    if (currentTbl?.status === "VACANT") {
      setConfirmVacate(false);
      setView("floor");
      showToast(`Table ${selectedTableNum} cleared and vacated`);
      return;
    }
    if (!confirmVacate) {
      setConfirmVacate(true);
      return;
    }
    useSharedBridge.getState().waiterVacatesTable(selectedTableNum);
    setConfirmVacate(false);
    setView("floor");
    showToast(`Table ${selectedTableNum} cleared and vacated`);
  };

  const handleSeatGuests = (count: number) => {
    waiterSeatsGuests(
      selectedTableNum,
      count,
      activeCaptain || "Floor Captain",
    );
    setSeatOpen(false);
    showToast(`${count} guests seated at ${selectedTableNum}`);
    // Keep on menu so waiter can immediately punch dishes
    setRightPanelTab("menu");
  };

  // Tables belonging to the active section (or all tables if ALL is selected)
  const sectionTables = tables.filter((t) => {
    if (selectedSection && selectedSection !== "ALL") {
      const allowed = SECTION_MATCH_MAP[selectedSection];
      if (allowed) {
        return allowed.some((sec) =>
          t.section.toLowerCase().includes(sec.toLowerCase()),
        );
      }
      return t.section.toLowerCase().includes(selectedSection.toLowerCase());
    }
    return true;
  });

  const sectionTableNums = new Set(
    sectionTables.map((t) => t.number.toLowerCase()),
  );
  const sectionReadyCount = readyTickets.filter(
    (tk) =>
      selectedSection === "ALL" ||
      sectionTableNums.has(tk.tableNumber.toLowerCase()),
  ).length;

  const stats = {
    occupied: sectionTables.filter((t) => t.status === "OCCUPIED").length,
    vacant: sectionTables.filter((t) => t.status === "VACANT").length,
    billing: sectionTables.filter((t) => t.status === "BILLING").length,
  };

  const totalFloorChairs = sectionTables.reduce(
    (acc, t) =>
      acc +
      (t.preMergeCapacity !== undefined ? t.preMergeCapacity : t.capacity || 0),
    0,
  );
  const totalOccupiedChairs = sectionTables.reduce((acc, t) => {
    if (t.status === "OCCUPIED" || t.status === "BILLING") {
      const cap =
        t.preMergeCapacity !== undefined ? t.preMergeCapacity : t.capacity;
      const occ = Math.min(cap, Math.max(1, t.guestCount || 1));
      return acc + occ;
    }
    return acc;
  }, 0);

  const currentTable = tables.find((t) => t.number === selectedTableNum);

  return (
    <div className="w-screen h-screen bg-[#18181B] flex flex-col items-center justify-center overflow-hidden select-none relative">
      {/* Tablet resolution indicator for desktop viewers */}
      <div className="absolute top-2.5 left-1/2 -translate-x-1/2 z-50 font-mono text-[10.5px] font-black text-stone-400 bg-stone-900/90 px-3.5 py-1 rounded-full border border-stone-800 shadow-md hidden lg:flex items-center gap-2">
        <span className="h-2 w-2 rounded-full bg-emerald-500 animate-pulse" />
        <span>Tablet Viewport · iPad Pro 11&quot; Landscape (1194 × 834)</span>
      </div>

      {/* Tablet device frame with authentic tablet chassis */}
      <div
        ref={frameRef}
        style={{
          width: TAB_W,
          height: TAB_H,
          transform: `scale(${scale})`,
          transformOrigin: "center center",
          flexShrink: 0,
          borderRadius: 28,
          overflow: "hidden",
          boxShadow:
            "0 0 0 10px #27272A, 0 0 0 12px #3F3F46, 0 25px 65px -12px rgba(0, 0, 0, 0.75)",
          background: "#FAF8F5",
          display: "flex",
          flexDirection: "column",
          fontFamily: "sans-serif",
          position: "relative",
          WebkitFontSmoothing: "antialiased",
          MozOsxFontSmoothing: "grayscale",
          textRendering: "optimizeLegibility",
        }}
        onTouchStart={onTouchStart}
        onTouchEnd={onTouchEnd}
      >
        {/* ── LOGIN VIEW ────────────────────────────────────────────────── */}
        <AnimatePresence mode="wait">
          {view === "login" && (
            <motion.div
              key="login"
              initial={{ opacity: 0 }}
              animate={{ opacity: 1 }}
              exit={{ opacity: 0 }}
              className="absolute inset-0 z-50"
            >
              <TabletLoginPage onLogin={handleLogin} />
            </motion.div>
          )}
        </AnimatePresence>

        {/* ── MAIN COCKPIT (shown for all non-login views) ──────────────── */}
        {view !== "login" && (
          <>
            {/* Toast */}
            <AnimatePresence>
              {toast && (
                <motion.div
                  initial={{ opacity: 0, y: -20 }}
                  animate={{ opacity: 1, y: 0 }}
                  exit={{ opacity: 0, y: -20 }}
                  className="absolute top-4 left-1/2 -translate-x-1/2 z-[200] bg-[#1C1917] text-white font-mono text-xs font-black px-6 py-3 rounded-2xl shadow-2xl flex items-center gap-2.5 border-2 border-stone-700"
                >
                  <CheckCircle2 className="h-4 w-4 text-emerald-400 stroke-[2.4]" />
                  <span>{toast}</span>
                </motion.div>
              )}
            </AnimatePresence>

            {/* ── TOP NAVIGATION BAR - High Quality & Crisp ──────────── */}
            <header className="h-[56px] border-b-2 border-stone-200 bg-white px-5 flex items-center justify-between shrink-0 z-10 shadow-2xs">
              {/* Brand / Captain Identity */}
              <div className="flex items-center gap-3">
                <div className="h-9 w-9 rounded-2xl bg-[#9C3D1E] flex items-center justify-center text-white font-black text-base shrink-0 shadow-xs border border-amber-400/40">
                  {(activeCaptain || "F")[0]}
                </div>
                <div>
                  <p className="font-mono text-[9px] font-black uppercase tracking-widest text-[#9C3D1E] leading-none">
                    Floor Captain
                  </p>
                  <p className="text-sm font-black text-stone-950 leading-tight mt-0.5 font-mono">
                    {activeCaptain || "Captain"}
                    <span className="font-mono font-bold text-stone-500 text-[10px] ml-2">
                      ·{" "}
                      {selectedSection === "ALL"
                        ? "All Sections"
                        : selectedSection}
                    </span>
                  </p>
                </div>
              </div>

              {/* Right controls */}
              <div className="flex items-center gap-2.5">
                {/* Floor stats chips */}
                <div className="flex items-center gap-3 font-mono text-xs font-black bg-stone-50 px-3.5 py-2 rounded-xl border-2 border-stone-200 shadow-2xs">
                  <span
                    className="flex items-center gap-1.5 text-amber-800"
                    title="Occupied Dining"
                  >
                    <span className="h-2.5 w-2.5 rounded-full bg-amber-500" />
                    <span>{stats.occupied}</span>
                  </span>
                  <span
                    className="flex items-center gap-1.5 text-emerald-800"
                    title="Vacant Ready"
                  >
                    <span className="h-2.5 w-2.5 rounded-full bg-emerald-500" />
                    <span>{stats.vacant}</span>
                  </span>
                  <span
                    className="flex items-center gap-1.5 text-purple-800"
                    title="Billing Check"
                  >
                    <span className="h-2.5 w-2.5 rounded-full bg-purple-600" />
                    <span>{stats.billing}</span>
                  </span>
                </div>

                {/* Shift revenue */}
                <button
                  type="button"
                  onClick={() => setShiftOpen(true)}
                  className="flex items-center gap-1.5 px-3.5 py-2 bg-stone-900 hover:bg-stone-800 text-white rounded-xl font-mono text-xs font-black transition cursor-pointer shadow-xs border border-stone-700"
                >
                  <TrendingUp className="h-4 w-4 text-emerald-400 stroke-[2.4]" />
                  <span>
                    ₹{shiftRevenue > 0 ? shiftRevenue.toLocaleString() : "0"}
                  </span>
                </button>

                {/* Separate Button 1: Customer Calls Drawer */}
                <button
                  type="button"
                  onClick={openCallsDrawer}
                  className={`relative flex items-center gap-1.5 px-3 py-2 rounded-xl border-2 font-mono text-xs font-black transition cursor-pointer ${
                    callsOpen
                      ? "bg-rose-600 text-white border-rose-600 shadow-xs"
                      : activePings.length > 0
                        ? "bg-rose-50 border-rose-400 text-rose-800 shadow-xs"
                        : "bg-stone-50 border-stone-300 text-stone-700 hover:bg-stone-100"
                  }`}
                  title="Customer Assistance Calls"
                >
                  <Bell className="h-4 w-4 stroke-[2.4]" />
                  <span>Calls</span>
                  {activePings.length > 0 && (
                    <span className="h-5 px-1.5 flex items-center justify-center bg-rose-600 text-white text-[10px] font-black rounded-full animate-pulse border border-white">
                      {activePings.length}
                    </span>
                  )}
                </button>

                {/* Separate Button 2: Kitchen Pickup Ready Drawer */}
                <button
                  type="button"
                  onClick={openKitchenDrawer}
                  className={`relative flex items-center gap-1.5 px-3 py-2 rounded-xl border-2 font-mono text-xs font-black transition cursor-pointer ${
                    pickupOpen
                      ? "bg-blue-600 text-white border-blue-600 shadow-xs"
                      : readyTickets.length > 0
                        ? "bg-blue-50 border-blue-400 text-blue-800 shadow-xs"
                        : "bg-stone-50 border-stone-300 text-stone-700 hover:bg-stone-100"
                  }`}
                  title="Kitchen Pickup Ready"
                >
                  <ChefHat className="h-4 w-4 stroke-[2.4]" />
                  <span>Pickup</span>
                  {readyTickets.length > 0 && (
                    <span className="h-5 px-1.5 flex items-center justify-center bg-blue-600 text-white text-[10px] font-black rounded-full animate-pulse border border-white">
                      {readyTickets.length}
                    </span>
                  )}
                </button>

                {/* Logout */}
                <button
                  type="button"
                  onClick={handleLogout}
                  className="p-2 hover:bg-stone-100 rounded-xl transition cursor-pointer text-stone-600 hover:text-stone-900 border border-stone-200"
                  title="End Shift"
                >
                  <LogOut className="h-4 w-4 stroke-[2.4]" />
                </button>
              </div>
            </header>

            {/* ── CONTENT AREA ────────────────────────────────────────── */}
            <div className="flex-1 flex overflow-hidden">
              {/* ════════════════════════════════════════════════════════
                  FLOOR VIEW (Left: grid | Right: floor summary)
              ════════════════════════════════════════════════════════ */}
              {view === "floor" && (
                <>
                  {/* Left: Floor grid with section filter and search side-by-side (matching Waiter Mobile) */}
                  <div className="w-[62%] border-r-2 border-stone-200 flex flex-col overflow-hidden bg-[#FAF8F5]">
                    {/* Sticky Toolbar: Left Section Filter (MY SECTION / ALL TABLES) | Right Search Input */}
                    <div className="px-4 py-2.5 border-b-2 border-stone-200 bg-white flex items-center justify-between gap-3 shrink-0 shadow-2xs">
                      {/* Left: MY SECTION & ALL TABLES */}
                      <div className="flex items-center gap-2 font-mono text-xs font-black">
                        <button
                          type="button"
                          onClick={() => {
                            setSectionFilter("MY");
                            setSelectedSection(
                              assignedSection !== "ALL"
                                ? assignedSection
                                : "ALL",
                            );
                          }}
                          className={`px-3.5 py-2 rounded-xl border-2 transition-all cursor-pointer flex items-center gap-1.5 shadow-2xs ${
                            sectionFilter === "MY"
                              ? "bg-[#9C3D1E] text-white border-[#9C3D1E] shadow-xs"
                              : "bg-stone-50 text-stone-700 border-stone-300 hover:bg-stone-100"
                          }`}
                          title={`Assigned Section: ${assignedSection}`}
                        >
                          <span>
                            {assignedSection !== "ALL"
                              ? `MY SECTION • ${assignedSection.toUpperCase()}`
                              : "MY SECTION"}
                          </span>
                        </button>
                        <button
                          type="button"
                          onClick={() => {
                            setSectionFilter("ALL");
                            setSelectedSection("ALL");
                          }}
                          className={`px-3.5 py-2 rounded-xl border-2 transition-all cursor-pointer flex items-center gap-1.5 shadow-2xs ${
                            sectionFilter === "ALL"
                              ? "bg-stone-900 text-white border-stone-900 shadow-xs"
                              : "bg-stone-50 text-stone-700 border-stone-300 hover:bg-stone-100"
                          }`}
                        >
                          <span>ALL TABLES</span>
                        </button>
                      </div>

                      {/* Right: Search table input beside section filter */}
                      <div className="relative flex-1 max-w-xs">
                        <Search className="h-4 w-4 absolute left-3 top-1/2 -translate-y-1/2 text-stone-400 stroke-[2.2]" />
                        <input
                          type="text"
                          placeholder="Search table…"
                          value={searchQuery}
                          onChange={(e) => setSearchQuery(e.target.value)}
                          className="w-full pl-9 pr-8 py-2 bg-stone-50 border-2 border-stone-300 focus:border-[#9C3D1E] rounded-xl text-xs font-mono font-bold text-stone-900 placeholder:text-stone-400 focus:outline-none transition shadow-2xs"
                        />
                        {searchQuery.length > 0 && (
                          <button
                            type="button"
                            onClick={() => setSearchQuery("")}
                            className="absolute right-2.5 top-1/2 -translate-y-1/2 text-stone-400 hover:text-stone-700 p-0.5 rounded-full"
                            title="Clear search"
                          >
                            <X className="h-3.5 w-3.5" />
                          </button>
                        )}
                      </div>
                    </div>
                    <TabletFloorMap
                      selectedTableNum={view === "floor" ? undefined : selectedTableNum}
                      selectedSection={selectedSection}
                      searchQuery={searchQuery}
                      onSelectTable={selectTable}
                      onSelectTableToPayment={(num) => {
                        setSelectedTableNum(num);
                        setSelectedChair("ALL");
                        setSplitInfo(null);
                        setCallsOpen(false);
                        setPickupOpen(false);
                        setRightPanelTab("payment");
                        setView("table-detail");
                      }}
                      onOpenMerge={(num) => {
                        setSelectedTableNum(num);
                        setMergeOpen(true);
                      }}
                    />
                  </div>

                  {/* Right: Floor summary */}
                  <div className="w-[38%] bg-white flex flex-col overflow-y-auto p-6 gap-4 font-sans">
                    <div className="flex items-center justify-between pb-1 border-b border-stone-200">
                      <div>
                        <h2 className="text-xl font-black text-stone-950 tracking-tight font-mono">
                          Floor Overview
                        </h2>
                        <p className="font-mono text-xs text-stone-500 font-bold mt-0.5">
                          {selectedSection === "ALL"
                            ? "All Sections"
                            : selectedSection}{" "}
                          · Live Status
                        </p>
                      </div>
                      <div className="flex items-center gap-1.5 px-2.5 py-1 rounded-xl bg-stone-100 border border-stone-300 font-mono text-xs font-bold text-stone-700">
                        <span className="h-2 w-2 rounded-full bg-emerald-500 animate-pulse" />
                        <span>{sectionTables.length} Tables</span>
                      </div>
                    </div>

                    {/* Status cards - Ultra Sharp */}
                    <div className="grid grid-cols-2 gap-3 font-mono">
                      {[
                        {
                          label: "Dining",
                          count: stats.occupied,
                          color: "bg-amber-50 border-amber-400 text-amber-950",
                          dot: "bg-amber-500",
                        },
                        {
                          label: "Vacant",
                          count: stats.vacant,
                          color:
                            "bg-emerald-50 border-emerald-400 text-emerald-950",
                          dot: "bg-emerald-500",
                        },
                        {
                          label: "Billing",
                          count: stats.billing,
                          color:
                            "bg-purple-50 border-purple-400 text-purple-950",
                          dot: "bg-purple-600",
                        },
                        {
                          label: "Ready Pass",
                          count: sectionReadyCount,
                          color: "bg-blue-50 border-blue-400 text-blue-950",
                          dot: "bg-blue-600",
                        },
                      ].map((s) => (
                        <div
                          key={s.label}
                          className={`p-4 rounded-2xl border-2 ${s.color} flex flex-col gap-1 shadow-2xs`}
                        >
                          <div className="flex items-center gap-2">
                            <span
                              className={`h-2.5 w-2.5 rounded-full ${s.dot}`}
                            />
                            <span className="text-xs font-black uppercase tracking-wider">
                              {s.label}
                            </span>
                          </div>
                          <span className="text-3xl font-black mt-1">
                            {s.count}
                          </span>
                          <span className="text-xs font-bold opacity-80">
                            tables
                          </span>
                        </div>
                      ))}
                    </div>

                    {/* Pending calls teaser */}
                    {activePings.length > 0 ? (
                      <button
                        type="button"
                        onClick={openCallsDrawer}
                        className="w-full flex items-center gap-3.5 p-4 rounded-2xl border-2 border-orange-300 bg-gradient-to-br from-amber-50 to-orange-50 text-left transition cursor-pointer hover:border-orange-400 shadow-2xs active:scale-98"
                      >
                        <div className="h-10 w-10 rounded-xl bg-orange-100 border border-orange-300 flex items-center justify-center shrink-0">
                          <Bell className="h-5 w-5 text-orange-600 stroke-[2.4]" />
                        </div>
                        <div className="flex-1 min-w-0">
                          <div className="flex items-center justify-between">
                            <p className="font-black text-sm text-stone-950 font-mono">
                              {activePings.length}{" "}
                              {activePings.length === 1
                                ? "Customer Call"
                                : "Customer Calls"}
                            </p>
                            <span className="font-mono text-[10px] font-black text-rose-700 bg-rose-100 border border-rose-300 px-2 py-0.5 rounded-full animate-pulse">
                              ACTIVE
                            </span>
                          </div>
                          <p className="font-mono text-xs text-stone-600 font-bold mt-0.5">
                            Tap to view &amp; attend calls
                          </p>
                        </div>
                        <ChevronRight className="h-5 w-5 text-stone-400 stroke-[2.5]" />
                      </button>
                    ) : (
                      <div className="flex items-center gap-2.5 p-3.5 rounded-2xl border border-stone-200 bg-stone-50/80 font-mono text-xs text-stone-600 font-bold">
                        <CheckCircle2 className="h-4 w-4 text-emerald-600 shrink-0" />
                        <span>All customer calls attended</span>
                      </div>
                    )}

                    {/* Ready food teaser - Blue color theme matching Kitchen Pass */}
                    {readyTickets.length > 0 ? (
                      <button
                        type="button"
                        onClick={openKitchenDrawer}
                        className="w-full flex items-center gap-3.5 p-4 rounded-2xl border-2 border-blue-300 bg-gradient-to-br from-blue-50 to-indigo-50/40 text-left transition cursor-pointer hover:border-blue-400 shadow-2xs active:scale-98"
                      >
                        <div className="h-10 w-10 rounded-xl bg-blue-100 border border-blue-300 flex items-center justify-center shrink-0">
                          <ChefHat className="h-5 w-5 text-blue-700 stroke-[2.4]" />
                        </div>
                        <div className="flex-1 min-w-0">
                          <div className="flex items-center justify-between">
                            <p className="font-black text-sm text-stone-950 font-mono">
                              {readyTickets.length}{" "}
                              {readyTickets.length === 1 ? "Order" : "Orders"}{" "}
                              Ready at Pass
                            </p>
                            <span className="font-mono text-[10px] font-black text-blue-800 bg-blue-100 border border-blue-300 px-2 py-0.5 rounded-full animate-pulse">
                              PICKUP
                            </span>
                          </div>
                          <p className="font-mono text-xs text-blue-700 font-bold mt-0.5">
                            Tap to open kitchen pickup
                          </p>
                        </div>
                        <ChevronRight className="h-5 w-5 text-blue-500 stroke-[2.5]" />
                      </button>
                    ) : (
                      <div className="flex items-center gap-2.5 p-3.5 rounded-2xl border border-stone-200 bg-stone-50/80 font-mono text-xs text-stone-600 font-bold">
                        <ChefHat className="h-4 w-4 text-blue-500 shrink-0" />
                        <span>Kitchen pass is clear · No ready dishes</span>
                      </div>
                    )}

                    {/* Steward & Floor Activity Summary */}
                    <div className="mt-auto p-4 rounded-2xl border-2 border-stone-200 bg-stone-50 space-y-2.5">
                      <div className="flex items-center justify-between text-xs font-mono">
                        <span className="text-stone-500 font-bold">
                          Logged In Steward
                        </span>
                        <span className="font-black text-stone-900">
                          {activeCaptain || "Floor Steward"}
                        </span>
                      </div>
                      <div className="flex items-center justify-between text-xs font-mono">
                        <span className="text-stone-500 font-bold">
                          Active Section
                        </span>
                        <span className="font-black text-[#9C3D1E]">
                          {selectedSection === "ALL"
                            ? "All Sections"
                            : selectedSection}
                        </span>
                      </div>
                      <div className="flex items-center justify-between text-xs font-mono pt-2 border-t border-stone-200">
                        <span className="text-stone-500 font-bold">
                          Seated Covers
                        </span>
                        <span className="font-black text-emerald-700">
                          {totalOccupiedChairs} / {totalFloorChairs} Guests
                        </span>
                      </div>
                    </div>
                  </div>
                </>
              )}

              {/* ════════════════════════════════════════════════════════
                  TABLE DETAIL (Left: Table Detail | Right: Customer Menu or Settle)
              ════════════════════════════════════════════════════════ */}
              {view === 'table-detail' && (
                <>
                  {/* Left (52%): Table detail panel */}
                  <div className="w-[52%] border-r border-[#EAE5DF] flex flex-col overflow-hidden">
                    <TabletTableDetail
                      tableNum={selectedTableNum}
                      selectedChair={selectedChair}
                      onSelectChair={setSelectedChair}
                      onBackToFloor={() => {
                        setView('floor');
                        setConfirmVacate(false);
                      }}
                      onAddDishes={() => setRightPanelTab("menu")}
                      onSettle={() => {
                        setSplitInfo(null);
                        setRightPanelTab("payment");
                      }}
                      onSeatGuests={() => {
                        if (selectedChair !== "ALL") {
                          waiterSeatsGuests(
                            selectedTableNum,
                            1,
                            activeCaptain || "Floor Captain",
                          );
                          showToast(
                            `Chair ${selectedChair} seated at ${selectedTableNum}`,
                          );
                          setRightPanelTab("menu");
                        } else {
                          setSeatOpen(true);
                        }
                      }}
                      onSplit={() => setSplitOpen(true)}
                      onMerge={() => setMergeOpen(true)}
                      onVacate={handleVacate}
                      activePanelTab={rightPanelTab}
                    />
                  </div>

                  {/* Right (48%): Menu or Payment panel */}
                  <div className="w-[48%] flex flex-col overflow-hidden relative bg-white">
                    <AnimatePresence mode="wait">
                      {rightPanelTab === "menu" && (
                        <motion.div
                          key="customer-menu"
                          initial={{ opacity: 0, x: 20 }}
                          animate={{ opacity: 1, x: 0 }}
                          exit={{ opacity: 0, x: -20 }}
                          transition={{ duration: 0.15 }}
                          className="absolute inset-0"
                        >
                          <Screen2Menu
                            isWaiterMode={true}
                            tabletMode={true}
                            tableNum={selectedTableNum}
                            seatNum={
                              typeof selectedChair === "number"
                                ? selectedChair
                                : undefined
                            }
                            waiterName={activeCaptain || "Floor Captain"}
                            onBack={() => setView("floor")}
                            onKOTFired={() => {
                              showToast(`KOT fired for ${selectedTableNum}!`);
                              setRightPanelTab("menu");
                            }}
                            onSwitchToPayment={() =>
                              setRightPanelTab("payment")
                            }
                          />
                        </motion.div>
                      )}

                      {rightPanelTab === "payment" && (
                        <motion.div
                          key="payment-settlement"
                          initial={{ opacity: 0, x: 20 }}
                          animate={{ opacity: 1, x: 0 }}
                          exit={{ opacity: 0, x: -20 }}
                          transition={{ duration: 0.15 }}
                          className="absolute inset-0"
                        >
                          <TabletPaymentPanel
                            tableNum={selectedTableNum}
                            selectedChair={selectedChair}
                            onSwitchToMenu={() => setRightPanelTab("menu")}
                            onDone={() => {
                              showToast(
                                `Settlement completed for ${selectedTableNum}`,
                              );
                              setView("floor");
                            }}
                            onOpenSplit={() => setSplitOpen(true)}
                            splitAmount={splitInfo?.amount}
                            splitLabel={splitInfo?.label}
                          />
                        </motion.div>
                      )}
                    </AnimatePresence>

                    {/* Vacate confirm overlay */}
                    {confirmVacate && (
                      <div className="absolute inset-0 bg-stone-950/60 flex items-center justify-center z-50">
                        <motion.div
                          initial={{ scale: 0.9, opacity: 0 }}
                          animate={{ scale: 1, opacity: 1 }}
                          className="bg-white rounded-3xl shadow-2xl p-6 w-72 space-y-4 text-center font-mono"
                        >
                          <p className="font-black text-stone-900 text-base">
                            Vacate {selectedTableNum}?
                          </p>
                          <p className="text-xs text-stone-500">
                            This clears active orders and resets the table
                            status to vacant.
                          </p>
                          <div className="flex gap-2">
                            <button
                              type="button"
                              onClick={() => setConfirmVacate(false)}
                              className="flex-1 py-2.5 rounded-xl border border-stone-200 font-bold text-xs text-stone-600 cursor-pointer hover:bg-stone-50 transition"
                            >
                              Cancel
                            </button>
                            <button
                              type="button"
                              onClick={handleVacate}
                              className="flex-1 py-2.5 rounded-xl bg-rose-600 hover:bg-rose-700 text-white font-black text-xs cursor-pointer transition shadow-xs"
                            >
                              Vacate
                            </button>
                          </div>
                        </motion.div>
                      </div>
                    )}
                  </div>
                </>
              )}
            </div>

            {/* ── Modals & Separate Drawers ─────────────────────────── */}
            {/* Customer Calls Drawer */}
            <TabletPingsDrawer
              open={callsOpen}
              onClose={() => setCallsOpen(false)}
              onSelectTable={(num) => {
                selectTable(num);
              }}
            />

            {/* Kitchen Pickup Drawer */}
            <TabletPickupDrawer
              open={pickupOpen}
              onClose={() => setPickupOpen(false)}
              onFocusTable={(num) => {
                selectTable(num);
              }}
            />

            {/* Seat Guests Mini-Modal */}
            {seatOpen && (
              <SeatGuestsModal
                tableNum={selectedTableNum}
                onClose={() => setSeatOpen(false)}
                onSeated={handleSeatGuests}
              />
            )}

            {/* Split Bill Modal */}
            <TabletSplitModal
              tableNum={selectedTableNum}
              open={splitOpen}
              onClose={() => setSplitOpen(false)}
              onSelectSplit={(amount, label) => {
                setSplitInfo({ amount, label });
                setRightPanelTab("payment");
              }}
            />

            {/* Merge / Unmerge Modal */}
            <TabletMergeModal
              tableNum={selectedTableNum}
              open={mergeOpen}
              onClose={() => setMergeOpen(false)}
              onMergedSuccess={(msg) => showToast(msg)}
            />

            {/* Shift Metrics Modal */}
            <TabletShiftModal
              open={shiftOpen}
              onClose={() => setShiftOpen(false)}
              captainName={activeCaptain || "Floor Captain"}
              sectionName={assignedSection || selectedSection || "Section A"}
            />
          </>
        )}
      </div>
    </div>
  );
}
