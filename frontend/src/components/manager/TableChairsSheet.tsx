'use client';

import React, { useState } from 'react';
import { useSharedBridge } from '../../store/useSharedBridge';
import { useManagerStore } from '../../store/useManagerStore';
import { INITIAL_MENU_ITEMS } from '../../data/menuItems';
import { computeBillTotals } from '../../lib/pricing';
import {
  X,
  Armchair,
  FileText,
  Utensils,
  Receipt,
  CheckCircle2,
  Printer,
  Trash2,
  ArrowRight,
  Sparkles,
  Clock,
  Users,
  PlusCircle,
} from 'lucide-react';
import { motion, AnimatePresence } from 'framer-motion';

interface Props {
  tableNumber: string;
  isModal?: boolean;
  onClose?: () => void;
}

export function TableChairsSheet({
  tableNumber,
  isModal = false,
  onClose,
}: Props) {
  const {
    tables,
    kdsTickets,
    waiterVacatesTable,
    waiterClearsChairAfterPayment,
    settledBills,
  } = useSharedBridge();
  const { setSelectedTableNumber, setSelectedSeatNumber, setCurrentScreen } = useManagerStore();

  const [selectedSeat, setSelectedSeat] = useState<'ALL' | number>('ALL');

  const cleanNum = (s: string) => (s || '').replace(/^(TABLE\s*|T-?)/i, '').trim();
  const targetNum = cleanNum(tableNumber);
  const table =
    tables.find((t) => cleanNum(t.number) === targetNum) || {
      id: 'tbl-01',
      number: tableNumber || 'T-01',
      section: 'Main Dining Hall',
      capacity: 4,
      status: 'VACANT' as const,
      guestCount: 0,
      seatedTime: '--',
      currentBill: 0,
      serverName: 'Floor Captain',
      kotCount: 0,
    };

  const capacity = table.capacity || 4;
  const isOccupied = table.status === 'OCCUPIED';
  const isBilling = table.status === 'BILLING';
  const isVacant = table.status === 'VACANT';

  // Find all active tickets for this table
  const groupPeers: string[] = table.mergeGroupPeers ?? [table.number];
  const tickets = kdsTickets.filter(
    (tk) =>
      groupPeers.some((peer) => cleanNum(peer) === cleanNum(tk.tableNumber))
  );

  // Unified items list
  interface ChairItem {
    id: string;
    name: string;
    quantity: number;
    price: number;
    totalPrice: number;
    options?: string;
    addOns?: string[];
    stage: 'PLACED' | 'RECEIVED' | 'PREPARING' | 'READY' | 'SERVED';
    seatNumber?: number;
    ticketId: string;
  }

  const allTableOrderedItems: ChairItem[] = [];

  tickets.forEach((tk) => {
    (tk.items || []).forEach((it) => {
      const activeMatch = table.activeItems?.find((ai) => ai.id === it.id);
      const isServed = it.stage === 'SERVED' || (it.stage as string) === 'Served' || activeMatch?.status === 'Served';
      const rawStage = isServed ? 'SERVED' : String(it.stage || tk.status || '').toUpperCase();
      const stage: ChairItem['stage'] =
        rawStage === 'SERVED'
          ? 'SERVED'
          : rawStage === 'READY' || rawStage === 'PLATED'
          ? 'READY'
          : rawStage === 'PREPARING' || rawStage === 'PREP' || rawStage === 'COOKING'
          ? 'PREPARING'
          : rawStage === 'RECEIVED'
          ? 'RECEIVED'
          : 'PLACED';

      const seat = it.seatNumber || tk.seatNumber || 1;
      const menuItem = INITIAL_MENU_ITEMS.find((m) => m.name.trim().toLowerCase() === it.name.trim().toLowerCase() || m.id === it.id);
      const unitPrice = it.price && it.price > 0 ? it.price : menuItem ? menuItem.price : 0;

      allTableOrderedItems.push({
        id: it.id,
        name: it.name,
        quantity: it.quantity,
        price: unitPrice,
        totalPrice: unitPrice * it.quantity,
        options: it.options,
        addOns: it.addOns || [],
        stage,
        seatNumber: seat,
        ticketId: tk.id,
      });
    });
  });

  // Fallback to table activeItems if tickets are empty
  if (allTableOrderedItems.length === 0 && table.activeItems && table.activeItems.length > 0) {
    table.activeItems.forEach((ai, idx) => {
      const rawStage = String(ai.status || '').toUpperCase();
      const stage: ChairItem['stage'] =
        rawStage === 'SERVED'
          ? 'SERVED'
          : rawStage === 'READY' || rawStage === 'PLATED'
          ? 'READY'
          : rawStage === 'PREPARING' || rawStage === 'PREP' || rawStage === 'COOKING'
          ? 'PREPARING'
          : rawStage === 'RECEIVED'
          ? 'RECEIVED'
          : 'PLACED';

      const seat = ai.seatNumber || 1;
      const menuItem = INITIAL_MENU_ITEMS.find((m) => m.name.trim().toLowerCase() === ai.name.trim().toLowerCase() || m.id === ai.id);
      const unitPrice = ai.price && ai.price > 0 ? ai.price : menuItem ? menuItem.price : 0;

      allTableOrderedItems.push({
        id: ai.id || `ai-${idx}`,
        name: ai.name,
        quantity: ai.quantity,
        price: unitPrice,
        totalPrice: unitPrice * ai.quantity,
        options: ai.options,
        stage,
        seatNumber: seat,
        ticketId: 'tbl-direct',
      });
    });
  }

  // Occupancy metrics
  const chairsWithOrders = new Set<number>();
  allTableOrderedItems.forEach((it) => {
    if (it.seatNumber) chairsWithOrders.add(it.seatNumber);
  });

  const occupiedGuests = Math.min(
    capacity,
    Math.max(chairsWithOrders.size, table.guestCount || (isOccupied || isBilling ? 1 : 0))
  );

  // Filtered items based on selected seat
  const displayedItems =
    selectedSeat === 'ALL'
      ? allTableOrderedItems
      : allTableOrderedItems.filter((i) => i.seatNumber === selectedSeat);

  // Pricing calculations
  const itemsSubtotal = displayedItems.reduce((sum, it) => sum + it.totalPrice, 0);
  const totalTableItemsSubtotal = allTableOrderedItems.reduce((sum, it) => sum + it.totalPrice, 0);

  const displayedSubtotal = isVacant
    ? 0
    : itemsSubtotal > 0
    ? itemsSubtotal
    : selectedSeat === 'ALL'
    ? Math.round((table.currentBill || 0) / 1.05)
    : occupiedGuests > 0 && (isOccupied || isBilling)
    ? Math.round(((table.currentBill || 0) / 1.05) / Math.max(1, occupiedGuests))
    : 0;

  const displayedTotals = computeBillTotals(displayedSubtotal, 0, 0);
  const displayedTax = isVacant ? 0 : displayedTotals.tax;
  const displayedTotal = isVacant ? 0 : displayedTotals.grandTotal;

  // Check whether payment is done for this table / chair from Waiter Mobile, Waiter Tablet, Customer, or Manager
  const normTable = `T-${String(parseInt(targetNum, 10) || 1).padStart(2, '0')}`;

  // Active stages indicate dishes currently placed or cooking in kitchen — payment cannot be settled yet
  const isItemActiveUnsettled = (stage: string) =>
    stage === 'PLACED' || stage === 'RECEIVED' || stage === 'PREPARING' || stage === 'READY';

  const chairsWithOrdersList = Array.from(
    new Set(allTableOrderedItems.map((i) => i.seatNumber).filter((s): s is number => typeof s === 'number'))
  );

  // Check if a chair has active cooking or unsettled items
  const chairHasUnsettledItems = (seatNum: number) =>
    allTableOrderedItems.some((i) => i.seatNumber === seatNum && isItemActiveUnsettled(i.stage));

  // Whole table payment is done ONLY when:
  // 1. Table is in 'BILLING' status (explicitly set upon full table payment by waiter mobile, tablet, customer, or manager), OR
  // 2. All chairs that ordered have settled their bills AND there are no active cooking/unsettled items on any chair.
  const allActiveChairsSettled =
    chairsWithOrdersList.length > 0 &&
    chairsWithOrdersList.every((seatNum) => {
      if (chairHasUnsettledItems(seatNum)) return false;
      return Boolean(
        settledBills?.[`${normTable}-CHAIR-${seatNum}`] ||
        settledBills?.[`${table.number}-CHAIR-${seatNum}`]
      );
    });

  const isTablePaid = isBilling || (allActiveChairsSettled && !isVacant && chairsWithOrdersList.length > 0);

  // Single chair payment:
  // A chair is paid ONLY if:
  // 1. The whole table is paid (isTablePaid / isBilling), OR
  // 2. This specific chair has a settled bill in settledBills AND has NO active cooking/unsettled items (PLACED, RECEIVED, PREPARING, READY).
  const isCurrentChairSettled =
    typeof selectedSeat === 'number' &&
    Boolean(
      settledBills?.[`${normTable}-CHAIR-${selectedSeat}`] ||
      settledBills?.[`${table.number}-CHAIR-${selectedSeat}`]
    ) &&
    !chairHasUnsettledItems(selectedSeat);

  const isSelectionPaid =
    !isVacant && (selectedSeat === 'ALL' ? isTablePaid : (isTablePaid || isCurrentChairSettled));

  // Vacate is enabled ONLY when payment is done and the table is not already vacant
  const isVacateEnabled = !isVacant && isSelectionPaid;

  // Print KOT is enabled ONLY when payment is done and the table is not already vacant
  const isPrintKOTEnabled = !isVacant && isSelectionPaid;

  // Add Items is enabled until payment is done (once paid by waiter mobile, customer, waiter tablet, or manager, cannot add extra items to settled bill)
  const isAddItemsEnabled = !isVacant && !isSelectionPaid;

  const handleOpenBilling = () => {
    setSelectedTableNumber(table.number);
    setSelectedSeatNumber(selectedSeat);
    setCurrentScreen(3); // Screen 03 Billing & POS
    onClose?.();
  };

  const handleAddItems = () => {
    if (!isAddItemsEnabled) return;
    handleOpenBilling();
  };

  const handlePrintKOT = () => {
    if (!isPrintKOTEnabled) return;
    alert(`Thermal Running KOT Printed for Table ${table.number}`);
  };

  const handleVacateTable = () => {
    if (!isVacateEnabled) return;

    if (selectedSeat !== 'ALL' && !isTablePaid && isCurrentChairSettled) {
      if (confirm(`Vacate Chair ${selectedSeat} on Table ${table.number}?`)) {
        waiterClearsChairAfterPayment(table.number, selectedSeat as number);
        setSelectedSeat('ALL');
      }
    } else {
      if (confirm(`Vacate Table ${table.number}? This will reset table to vacant.`)) {
        waiterVacatesTable(table.number);
        onClose?.();
      }
    }
  };

  const getStageBadge = (stage: ChairItem['stage']) => {
    switch (stage) {
      case 'SERVED':
        return { text: 'SERVED', cls: 'bg-slate-100 text-slate-700 border-slate-300' };
      case 'READY':
        return { text: 'READY', cls: 'bg-emerald-100 text-emerald-800 border-emerald-300' };
      case 'PREPARING':
        return { text: 'PREPARING', cls: 'bg-amber-100 text-amber-800 border-amber-300' };
      case 'RECEIVED':
        return { text: 'RECEIVED', cls: 'bg-blue-100 text-blue-800 border-blue-300' };
      default:
        return { text: 'PLACED', cls: 'bg-orange-100 text-orange-800 border-orange-300' };
    }
  };

  const content = (
    <div className="flex flex-col h-full bg-[#FAF8F5] font-mono text-slate-900 select-none">
      {/* Table Identity Header */}
      <div className="p-4 bg-white border-b border-[#EAE5DF] flex items-center justify-between gap-3 shrink-0">
        <div className="flex items-center gap-3">
          <div className="w-10 h-10 rounded-xl bg-[#9C3D1E] text-white flex items-center justify-center font-black shadow-xs">
            <Armchair className="h-5 w-5" />
          </div>
          <div>
            <div className="flex items-center gap-2">
              <h2 className="text-lg md:text-xl font-black text-slate-900 tracking-tight">
                Table {table.number}
              </h2>
              <span
                className={`text-[10px] font-black px-2 py-0.5 rounded border uppercase ${
                  isOccupied
                    ? 'bg-[#9C3D1E] text-white border-[#9C3D1E]'
                    : isBilling
                    ? 'bg-amber-100 text-amber-900 border-amber-400'
                    : 'bg-emerald-100 text-emerald-800 border-emerald-300'
                }`}
              >
                {table.status}
              </span>
            </div>
            <p className="text-[11px] text-slate-500 font-bold">
              {table.section} • {occupiedGuests}/{capacity} Chairs Occupied • {table.serverName}
            </p>
          </div>
        </div>

        <div className="flex items-center gap-2">
          {isModal && onClose && (
            <button
              onClick={onClose}
              className="p-1.5 rounded-lg bg-slate-100 hover:bg-slate-200 text-slate-600 transition"
              title="Close"
            >
              <X className="h-5 w-5" />
            </button>
          )}
        </div>
      </div>

      {/* ── INTERACTIVE CHAIR NAVIGATION (IDENTICAL TO WAITER MOBILE) ── */}
      <div className="p-3 bg-white border-b border-[#EAE5DF] shrink-0">
        <div className="flex items-center justify-between mb-2">
          <span className="text-[11px] font-black text-slate-500 uppercase tracking-wider flex items-center gap-1.5">
            <Armchair className="h-3.5 w-3.5 text-[#9C3D1E]" />
            <span>Select Chair To Inspect Dishes:</span>
          </span>
          <span className="text-[10px] font-bold text-slate-400">
            {capacity} Total Chairs
          </span>
        </div>

        {/* Rail of Chairs */}
        <div className="flex items-center gap-2 overflow-x-auto pb-1 scrollbar-thin">
          {/* All Table Card */}
          <button
            type="button"
            onClick={() => setSelectedSeat('ALL')}
            className={`p-2.5 rounded-xl font-mono text-xs font-black border-2 transition flex flex-col items-center justify-between h-[78px] min-w-[85px] shrink-0 shadow-2xs active:scale-95 ${
              selectedSeat === 'ALL'
                ? 'bg-stone-900 text-white border-stone-900 ring-2 ring-stone-900/30'
                : 'bg-white text-stone-700 border-[#EAE5DF] hover:bg-[#FAF8F5]'
            }`}
          >
            <FileText className="h-4 w-4 mb-0.5 shrink-0" />
            <span className="truncate w-full text-center">All Table</span>
            <span className="text-[10px] opacity-80 shrink-0 font-bold">
              ₹ {table.currentBill}
            </span>
          </button>

          {/* Individual Chairs 1..N */}
          {Array.from({ length: capacity }).map((_, idx) => {
            const seatNum = idx + 1;
            const isSelected = selectedSeat === seatNum;
            const chairItems = allTableOrderedItems.filter((i) => i.seatNumber === seatNum);
            const hasOrders = chairItems.length > 0;
            const isSeated = hasOrders || (chairsWithOrders.size === 0 && seatNum <= occupiedGuests);
            const chairSub = chairItems.reduce((s, it) => s + it.totalPrice, 0);
            const chairAmt =
              chairSub > 0
                ? Math.round(chairSub * 1.05)
                : isSeated && table.currentBill > 0
                ? Math.round(table.currentBill / Math.max(1, occupiedGuests))
                : 0;

            const hasReadyItem = chairItems.some((i) => i.stage === 'READY');

            return (
              <button
                key={seatNum}
                type="button"
                onClick={() => setSelectedSeat(seatNum)}
                className={`p-2.5 rounded-xl font-mono text-xs font-black border-2 transition-all active:scale-95 flex flex-col items-center justify-between h-[78px] min-w-[85px] shrink-0 relative select-none shadow-2xs ${
                  isSelected
                    ? 'bg-[#9C3D1E] text-white border-[#9C3D1E] shadow-sm ring-2 ring-[#9C3D1E]/40'
                    : hasOrders
                    ? 'bg-amber-100 text-amber-950 border-amber-400 hover:bg-amber-200'
                    : isSeated
                    ? 'bg-amber-50 text-amber-950 border-amber-300 hover:bg-amber-100'
                    : 'bg-white text-slate-400 border-dashed border-slate-300 hover:bg-[#FAF8F5]'
                }`}
              >
                {hasReadyItem && (
                  <span className="absolute -top-1 -left-1 h-3.5 w-3.5 rounded-full bg-emerald-500 border-2 border-white animate-pulse" />
                )}

                <div className="flex items-center gap-1">
                  <Armchair className="h-3.5 w-3.5" />
                  <span>Chair {seatNum}</span>
                </div>

                <span
                  className={`text-[9px] px-1.5 py-0.5 rounded font-bold uppercase truncate max-w-full ${
                    isSelected
                      ? 'bg-white/20 text-white'
                      : hasOrders
                      ? 'bg-amber-200 text-amber-900'
                      : isSeated
                      ? 'bg-amber-100 text-amber-900'
                      : 'bg-slate-100 text-slate-500'
                  }`}
                >
                  {hasOrders ? 'Ordered' : isSeated ? 'Seated' : 'Available'}
                </span>

                <span className="text-[10px] opacity-80 shrink-0 font-bold">
                  {chairAmt > 0 ? `₹ ${chairAmt}` : '--'}
                </span>
              </button>
            );
          })}
        </div>
      </div>

      {/* Selected Chair / All Table Breakdown Header */}
      <div className="px-4 py-2.5 bg-stone-100 border-b border-[#EAE5DF] flex items-center justify-between shrink-0">
        <div className="flex items-center gap-2">
          <span className="text-xs font-black text-slate-900 uppercase">
            {selectedSeat === 'ALL'
              ? `Table Orders (${tickets.length || (allTableOrderedItems.length > 0 ? 1 : 0)} KOT)`
              : `Chair ${selectedSeat} Breakdown`}
          </span>
          <span className="text-[11px] font-bold text-slate-500">
            • {displayedItems.reduce((s, i) => s + i.quantity, 0)} Items
          </span>
        </div>
        <div className="flex items-center gap-2">
          <button
            type="button"
            onClick={handleAddItems}
            disabled={!isAddItemsEnabled}
            className={`flex items-center gap-1 px-2 py-0.5 rounded font-mono text-[10px] font-black transition shadow-2xs ${
              isAddItemsEnabled
                ? 'bg-[#9C3D1E] hover:bg-orange-700 text-white cursor-pointer active:scale-95'
                : 'bg-stone-200 text-stone-400 border border-stone-300 cursor-not-allowed opacity-60'
            }`}
            title={
              isAddItemsEnabled
                ? 'Add dishes or extra items to this table/chair'
                : 'Bill already paid — cannot add items to a settled bill. Vacate table first to seat new orders.'
            }
          >
            <PlusCircle className="h-3 w-3" />
            <span>+ Add Items</span>
          </button>
          <span
            className={`text-[10px] font-black uppercase px-2 py-0.5 rounded border ${
              selectedSeat === 'ALL'
                ? isBilling || isTablePaid || (table.currentBill === 0 && !isOccupied)
                  ? 'bg-emerald-100 text-emerald-800 border-emerald-300'
                  : 'bg-orange-100 text-orange-900 border-orange-300'
                : isSelectionPaid
                ? 'bg-emerald-100 text-emerald-800 border-emerald-300'
                : displayedItems.length > 0
                ? 'bg-amber-100 text-amber-900 border-amber-300'
                : (typeof selectedSeat === 'number' && selectedSeat <= occupiedGuests)
                ? 'bg-amber-50 text-amber-800 border-amber-200'
                : 'bg-emerald-50 text-emerald-700 border-emerald-200'
            }`}
          >
            {selectedSeat === 'ALL'
              ? isBilling || isTablePaid
                ? 'BILLING'
                : isOccupied
                ? 'ACTIVE'
                : 'VACANT'
              : isSelectionPaid
              ? 'PAID'
              : displayedItems.length > 0
              ? 'ACTIVE ORDERS'
              : (typeof selectedSeat === 'number' && selectedSeat <= occupiedGuests)
              ? 'SEATED'
              : 'AVAILABLE'}
          </span>
        </div>
      </div>

      {/* Dishes List */}
      <div className="flex-1 p-4 overflow-y-auto space-y-2 min-h-0">
        {displayedItems.length > 0 ? (
          displayedItems.map((item, idx) => {
            const badge = getStageBadge(item.stage);
            return (
              <div
                key={item.id || idx}
                className="p-3 rounded-xl bg-white border border-slate-200/90 shadow-2xs flex items-center justify-between gap-3"
              >
                <div className="min-w-0 flex-1">
                  <div className="flex items-center gap-2">
                    <span className="font-black text-orange-600 text-xs shrink-0">
                      {item.quantity}x
                    </span>
                    <span className="font-bold text-slate-900 text-xs truncate">
                      {item.name}
                    </span>
                    {item.seatNumber && (
                      <span className="text-[9px] font-black px-1.5 py-0.5 rounded bg-amber-100 text-amber-900 border border-amber-300 shrink-0">
                        Chair {item.seatNumber}
                      </span>
                    )}
                  </div>
                  {item.options && (
                    <div className="text-[10px] text-slate-400 mt-0.5 truncate">
                      Choice: {item.options}
                    </div>
                  )}
                  {item.addOns && item.addOns.length > 0 && (
                    <div className="text-[10px] text-slate-400 truncate">
                      Add-ons: {item.addOns.join(', ')}
                    </div>
                  )}
                </div>

                <div className="flex items-center gap-3 shrink-0">
                  <span
                    className={`text-[10px] font-black px-2 py-0.5 rounded border ${badge.cls}`}
                  >
                    {badge.text}
                  </span>
                  <span className="font-mono text-xs font-black text-slate-900 min-w-[55px] text-right">
                    ₹ {item.totalPrice}
                  </span>
                </div>
              </div>
            );
          })
        ) : (
          <div className="p-8 text-center bg-white rounded-xl border border-dashed border-slate-200 flex flex-col items-center justify-center gap-2 text-slate-400">
            <Armchair className="h-8 w-8 text-slate-300" />
            <p className="font-bold text-xs text-slate-600">
              {selectedSeat === 'ALL'
                ? 'No items currently ordered on this table'
                : `No active orders placed for Chair ${selectedSeat}`}
            </p>
            <p className="text-[11px] text-slate-400">
              {selectedSeat === 'ALL'
                ? 'Table is ready for new guest orders'
                : typeof selectedSeat === 'number' && selectedSeat <= occupiedGuests
                ? 'Guest is seated • Waiting to place dishes'
                : 'Chair is available for dining'}
            </p>
          </div>
        )}
      </div>

      {/* Bill & Actions Footer */}
      <div className="p-4 bg-white border-t border-[#EAE5DF] space-y-2.5 shrink-0">
        {/* Bill Summary */}
        <div className="p-3 bg-[#FAF8F5] rounded-xl border border-slate-200 flex items-center justify-between text-xs font-mono">
          <div>
            <div className="flex items-center gap-2">
              <span className="font-bold text-slate-500 text-[11px] block">
                {selectedSeat === 'ALL' ? 'TOTAL TABLE BILL' : `CHAIR ${selectedSeat} BILL`} (INC. 5% GST)
              </span>
              {!isVacant && (
                <span
                  className={`text-[9px] font-black uppercase px-1.5 py-0.5 rounded border ${
                    isSelectionPaid
                      ? 'bg-emerald-100 text-emerald-800 border-emerald-300'
                      : 'bg-amber-100 text-amber-800 border-amber-300'
                  }`}
                >
                  {isSelectionPaid ? 'PAID' : 'PAYMENT PENDING'}
                </span>
              )}
            </div>
            <span className="text-[10px] text-slate-400">
              Subtotal: ₹{displayedSubtotal} • GST: ₹{displayedTax}
            </span>
          </div>
          <span className="text-xl font-black text-slate-900">
            ₹ {displayedTotal}.00
          </span>
        </div>

        {/* Buttons Row */}
        <div className="grid grid-cols-3 gap-2">
          <button
            type="button"
            onClick={handleOpenBilling}
            className="col-span-1 bg-[#9C3D1E] hover:bg-orange-700 text-white font-mono text-xs font-black py-2.5 px-3 rounded-xl transition shadow-xs flex items-center justify-center gap-1.5"
          >
            <Receipt className="h-4 w-4" />
            <span>POS Bill</span>
          </button>
          <button
            type="button"
            onClick={handlePrintKOT}
            disabled={!isPrintKOTEnabled}
            title={
              isVacant
                ? 'Table is already vacant'
                : isPrintKOTEnabled
                ? `Print Running KOT for Table ${table.number}`
                : 'Payment pending — Print KOT is enabled only after payment is completed on Waiter Mobile, Tablet, Customer, or Manager side'
            }
            className={`col-span-1 font-mono text-xs font-bold py-2.5 px-3 rounded-xl transition flex items-center justify-center gap-1.5 ${
              isPrintKOTEnabled
                ? 'bg-white hover:bg-slate-50 border border-slate-300 text-slate-700 cursor-pointer shadow-xs active:scale-95'
                : 'bg-stone-100 border border-stone-200 text-stone-400 cursor-not-allowed opacity-60'
            }`}
          >
            <Printer className="h-4 w-4" />
            <span>Print KOT</span>
          </button>
          <button
            type="button"
            onClick={handleVacateTable}
            disabled={!isVacateEnabled}
            title={
              isVacant
                ? 'Table is already vacant'
                : isVacateEnabled
                ? selectedSeat !== 'ALL' && !isTablePaid
                  ? `Vacate Chair ${selectedSeat}`
                  : `Vacate Table ${table.number}`
                : 'Payment pending — Vacate is enabled only after payment is completed on Waiter Mobile, Tablet, Customer, or Manager side'
            }
            className={`col-span-1 font-mono text-xs font-bold py-2.5 px-3 rounded-xl transition flex items-center justify-center gap-1.5 ${
              isVacateEnabled
                ? 'bg-rose-50 hover:bg-rose-100 border border-rose-300 text-rose-700 cursor-pointer shadow-xs active:scale-95'
                : 'bg-stone-100 border border-stone-200 text-stone-400 cursor-not-allowed opacity-60'
            }`}
          >
            <Trash2 className="h-4 w-4" />
            <span>{selectedSeat !== 'ALL' && !isTablePaid && isCurrentChairSettled ? `Vacate C${selectedSeat}` : 'Vacate'}</span>
          </button>
        </div>

        {/* Helper prompt if payment is pending */}
        {!isVacateEnabled && !isVacant && (
          <p className="text-[10px] text-amber-800 font-mono text-center font-bold bg-amber-50 py-1.5 px-2 rounded-lg border border-amber-200">
            Payment pending • Print KOT &amp; Vacate enable after payment on Waiter Mobile, Tablet, Customer, or Manager side
          </p>
        )}
      </div>
    </div>
  );

  if (isModal) {
    return (
      <div className="fixed inset-0 z-50 bg-black/50 backdrop-blur-xs flex items-center justify-center p-3 md:p-6 animate-in fade-in duration-150">
        <motion.div
          initial={{ scale: 0.95, opacity: 0 }}
          animate={{ scale: 1, opacity: 1 }}
          exit={{ scale: 0.95, opacity: 0 }}
          className="w-full max-w-2xl max-h-[90vh] bg-white rounded-2xl shadow-2xl border border-slate-300 overflow-hidden flex flex-col"
        >
          {content}
        </motion.div>
      </div>
    );
  }

  return (
    <div className="w-full h-full rounded-xl border border-[#EAE5DF] overflow-hidden shadow-xs flex flex-col">
      {content}
    </div>
  );
}
