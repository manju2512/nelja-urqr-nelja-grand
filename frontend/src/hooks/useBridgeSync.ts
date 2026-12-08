"use client";

import { useEffect, useRef } from "react";
import { getAuthToken } from "../services/apiClient";
import { kdsApi, menuApi, pingApi, settlementApi, tableApi } from "../services/endpoints";
import { realtimeClient } from "../services/realtimeClient";
import { useSharedBridge } from "../store/useSharedBridge";

export function useBridgeSync(topic: string = "floor:all") {
  const syncingRef = useRef(false);
  const pendingResyncRef = useRef(false);
  const debounceTimerRef = useRef<ReturnType<typeof setTimeout> | null>(null);

  useEffect(() => {
    if (typeof window === "undefined") return;
    let mounted = true;

    const hydrateFromBackend = async () => {
      if (!mounted) return;
      if (syncingRef.current) {
        pendingResyncRef.current = true;
        return;
      }
      syncingRef.current = true;
      try {
        const hasAuth = Boolean(getAuthToken());
        const [tablesRes, ticketsRes, menuRes, pingsRes, settlementRes] = await Promise.allSettled([
          tableApi.getAll(),
          hasAuth ? kdsApi.getTickets() : Promise.resolve(null),
          menuApi.getAll(),
          hasAuth ? pingApi.getPending() : Promise.resolve(null),
          hasAuth ? settlementApi.getSessions() : Promise.resolve(null),
        ]);

        if (!mounted) return;
        const patch: Record<string, any> = {};

        let mappedTickets: any[] | null = null;
        if (ticketsRes.status === "fulfilled" && Array.isArray(ticketsRes.value)) {
          mappedTickets = ticketsRes.value.map((tk: any) => ({
            id: tk.id,
            orderId: tk.orderId,
            tableNumber: tk.tableNumber,
            seatNumber: tk.seatNumber || 1,
            serverName: tk.serverName || "System",
            status: tk.status,
            source: tk.source || "CUSTOMER",
            elapsedMinutes: tk.elapsedMinutes ?? 0,
            createdAt: tk.createdAt,
            items: (tk.items || []).map((it: any) => {
              const qty = Math.max(1, Number(it.quantity ?? 1));
              const effectiveUnit = Math.round(Number(it.lineTotal ?? Number(it.unitPrice ?? 0) * qty) / qty);
              return {
                id: it.id,
                menuItemId: it.menuItemId,
                name: it.name,
                quantity: qty,
                price: effectiveUnit,
                unitPrice: effectiveUnit,
                totalPrice: Number(it.lineTotal ?? effectiveUnit * qty),
                stage: it.stage || "PLACED",
                prepMode: it.prepMode || "Dum Pot",
                options: it.selectedOption || undefined,
                selectedOption: it.selectedOption || undefined,
                addOns: it.addOns || [],
                notes: it.notes,
                seatNumber: it.seatNumber || tk.seatNumber || 1,
              };
            }),
          }));
          patch.kdsTickets = mappedTickets;
        }

        if (tablesRes.status === "fulfilled" && Array.isArray(tablesRes.value) && tablesRes.value.length > 0) {
          const prevTables = useSharedBridge.getState().tables;
          const prevByNum = new Map(prevTables.map((t) => [t.number, t]));
          const ticketsForItems = mappedTickets ?? useSharedBridge.getState().kdsTickets;

          const mergeGroups = new Map<string, string[]>();
          for (const r of tablesRes.value) {
            if (r.mergeGroupId) {
              const list = mergeGroups.get(r.mergeGroupId) || [];
              list.push(r.tableNumber);
              mergeGroups.set(r.mergeGroupId, list);
            }
          }
          mergeGroups.forEach((arr) => arr.sort());

          patch.tables = tablesRes.value.map((row: any) => {
            const existing = prevByNum.get(row.tableNumber);
            const currentBill = row.currentBill !== undefined && row.currentBill !== null
              ? Number(row.currentBill)
              : (existing?.currentBill ?? 0);

            const tblTickets = ticketsForItems.filter((tk: any) => tk.tableNumber === row.tableNumber);
            const derivedActiveItems = tblTickets.flatMap((tk: any) =>
              (tk.items || []).map((it: any) => ({
                id: it.id,
                name: it.name,
                quantity: it.quantity,
                price: Number(it.unitPrice ?? it.price ?? 0),
                seatNumber: it.seatNumber || tk.seatNumber || 1,
                options: it.options || it.selectedOption || undefined,
                status:
                  it.stage === "SERVED" ? "Served"
                  : it.stage === "PLATED" || it.stage === "READY" ? "Ready"
                  : it.stage === "PREP" || it.stage === "PREPARING" ? "Cooking"
                  : it.stage === "RECEIVED" ? "Received"
                  : "Placed",
              }))
            );

            const peers = row.mergeGroupId ? mergeGroups.get(row.mergeGroupId) : undefined;
            const mergedWith = peers && peers.length > 1 ? peers[0] : undefined;

            return {
              ...(existing || {}),
              id: row.id,
              number: row.tableNumber,
              section: row.section,
              capacity: row.capacity,
              status: row.status,
              guestCount: row.guestCount ?? 0,
              currentBill,
              serverName: row.status === "VACANT" ? "Floor Captain" : (row.serverName || existing?.serverName || "Floor Captain"),
              captainName: row.serverName || existing?.serverName || "Floor Captain",
              kotCount: row.kotCount ?? 0,
              mergeGroupId: row.mergeGroupId || undefined,
              mergedWith,
              mergeGroupPeers: peers && peers.length > 1 ? peers : undefined,
              isMergeConfirmed: Boolean(row.mergeConfirmed),
              removedChairs: Array.isArray(row.removedChairs) ? row.removedChairs : [],
              seatedTime: row.seatedTime || existing?.seatedTime,
              activeItems: derivedActiveItems,
            };
          });
        }

        if (menuRes.status === "fulfilled" && Array.isArray(menuRes.value) && menuRes.value.length > 0) {
          patch.inventory86 = menuRes.value.map((m: any) => ({
            id: m.id,
            name: m.name,
            category: m.category,
            is86: Boolean(m.is86),
            prepDelayMinutes: Number(m.prepDelayMinutes ?? 0),
          }));
        }

        if (pingsRes.status === "fulfilled" && Array.isArray(pingsRes.value)) {
          patch.pings = pingsRes.value.map((p: any) => ({
            id: p.id,
            tableNumber: p.tableNumber,
            seatNumber: p.seatNumber || 1,
            type: p.type,
            guestName: p.guestName || "Guest",
            message: p.message || "",
            status: p.status,
            timestamp: p.createdAt,
          }));
        }

        if (settlementRes.status === "fulfilled" && settlementRes.value) {
          if (settlementRes.value.sessions) {
            const normalizedSessions: Record<string, any> = {};
            for (const [k, s] of Object.entries<any>(settlementRes.value.sessions)) {
              let parsedSnapshot: any = s.billSnapshot ?? undefined;
              if (!parsedSnapshot && s.snapshotJson) {
                try { parsedSnapshot = JSON.parse(s.snapshotJson); } catch {}
              }
              normalizedSessions[k] = {
                tableNumber: s.tableNumber,
                seatNumber: s.seatNumber ?? undefined,
                grandTotal: Number(s.amount ?? s.grandTotal ?? 0),
                method: s.paymentMethod || s.method || "UPI",
                isUpiVerified: Boolean(s.upiVerified ?? s.isUpiVerified),
                initiatedBy: s.initiatedBy || "Waiter",
                initiatedAt: s.initiatedAt
                  ? Number(s.initiatedAt)
                  : (s.updatedAt ? new Date(s.updatedAt).getTime() : Date.now()),
                billSnapshot: parsedSnapshot,
              };
            }
            patch.activeSettlementSessions = normalizedSessions;
          }
          if (settlementRes.value.settledBills) {
            const normalizedBills: Record<string, any> = {};
            for (const [k, b] of Object.entries<any>(settlementRes.value.settledBills)) {
              let parsedSnap: any = null;
              if (b.snapshotJson) {
                try { parsedSnap = JSON.parse(b.snapshotJson); } catch {}
              }
              normalizedBills[k] = parsedSnap || {
                invoiceNumber: b.invoiceNumber || `INV-${k}`,
                tableName: b.tableNumber,
                seatNumber: b.seatNumber ?? undefined,
                grandTotal: Number(b.amount ?? 0),
                method: b.paymentMethod || "UPI",
                bankUtr: b.bankUtr || "",
                timestamp: b.updatedAt ? new Date(b.updatedAt).getTime() : Date.now(),
                items: [],
              };
            }
            patch.settledBills = normalizedBills;
          }
        }

        if (Object.keys(patch).length > 0) {
          useSharedBridge.setState(patch);
        }
      } finally {
        syncingRef.current = false;
        if (pendingResyncRef.current && mounted) {
          pendingResyncRef.current = false;
          void hydrateFromBackend();
        }
      }
    };

    const scheduleHydrate = () => {
      if (debounceTimerRef.current) clearTimeout(debounceTimerRef.current);
      debounceTimerRef.current = setTimeout(() => {
        void hydrateFromBackend();
      }, 60);
    };

    void hydrateFromBackend();
    const unsubscribe = realtimeClient.subscribe(topic, () => scheduleHydrate());

    const handleVisibility = () => {
      if (document.visibilityState === "visible") scheduleHydrate();
    };
    const handleOnline = () => scheduleHydrate();
    const handleAuthUpdated = () => scheduleHydrate();
    document.addEventListener("visibilitychange", handleVisibility);
    window.addEventListener("online", handleOnline);
    window.addEventListener("urqrAuthUpdated", handleAuthUpdated);

    return () => {
      mounted = false;
      unsubscribe();
      document.removeEventListener("visibilitychange", handleVisibility);
      window.removeEventListener("online", handleOnline);
      window.removeEventListener("urqrAuthUpdated", handleAuthUpdated);
      if (debounceTimerRef.current) clearTimeout(debounceTimerRef.current);
    };
  }, [topic]);
}
