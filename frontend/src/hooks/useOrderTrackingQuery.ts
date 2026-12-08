"use client";

import { useMemo } from "react";
import { useSharedBridge } from "../store/useSharedBridge";

export function deriveOverallStage(stages: string[]): string {
  if (!stages.length) return "PLACED";
  if (stages.every((s) => s === "SERVED")) return "SERVED";
  if (stages.every((s) => s === "PLATED" || s === "SERVED")) return "PLATED";
  if (stages.some((s) => s === "PREP" || s === "PREPARING" || s === "PLATED" || s === "SERVED")) return "PREP";
  return "PLACED";
}

export function useOrderTrackingQuery(tableId?: string) {
  const kdsTickets = useSharedBridge((s) => s.kdsTickets);
  const norm = (tableId || "T-01").replace(/[^0-9]/g, "");

  const tickets = useMemo(() => {
    return kdsTickets.filter((tk) => {
      const tkNum = (tk.tableNumber || "").replace(/[^0-9]/g, "");
      return tkNum === norm;
    });
  }, [kdsTickets, norm]);

  const allStages = useMemo(
    () => tickets.flatMap((tk) => (tk.items || []).map((i: any) => i.stage || "PLACED")),
    [tickets]
  );

  return {
    tickets,
    overallStage: deriveOverallStage(allStages),
    isLoading: false,
  };
}
