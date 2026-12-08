"use client";

import { useQuery } from "@tanstack/react-query";
import { INITIAL_MENU_ITEMS } from "../data/menuItems";
import { menuApi } from "../services/endpoints";
import type { MenuItem } from "../types/customer";

async function fetchLiveMenu(): Promise<MenuItem[]> {
  try {
    const rows = await menuApi.getAll();
    if (!Array.isArray(rows) || rows.length === 0) return INITIAL_MENU_ITEMS;
    return rows.map((r: any) => ({
      id: r.id,
      name: r.name,
      price: Number(r.price),
      category: r.category,
      badge: r.badge || undefined,
      description: r.description || "",
      imagePlaceholder: (r.name || "").toUpperCase(),
      image: r.imageUrl || `/images/dishes/${r.id}.webp`,
      prepMode: r.prepMode || "Dum Pot",
      optionsGroup1: r.optionsGroup1Json ? safeJsonParse(r.optionsGroup1Json) : undefined,
      optionsGroup2: r.optionsGroup2Json ? safeJsonParse(r.optionsGroup2Json) : undefined,
    }));
  } catch {
    return INITIAL_MENU_ITEMS;
  }
}

function safeJsonParse(v: any) { if (!v) return undefined; try { return JSON.parse(v); } catch { return undefined; } }

export function useMenuQuery() {
  return useQuery<MenuItem[]>({
    queryKey: ["menu", "catalog"],
    queryFn: fetchLiveMenu,
    initialData: INITIAL_MENU_ITEMS,
    staleTime: 60_000,
    refetchOnWindowFocus: false,
  });
}
