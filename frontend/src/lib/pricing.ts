/**
 * Single canonical pricing, GST (exact 5% split into 2.5% CGST + 2.5% SGST),
 * table/seat normalization, and dietary classifier shared across Customer,
 * Waiter Mobile, Waiter Tablet, and Manager Billing POS.
 * Matches backend OrderService.java and PaymentService.java calculations exactly.
 */
export interface BillTotals {
  subtotal: number;
  discount: number;
  taxable: number;
  cgst: number;
  sgst: number;
  tax: number;
  tip: number;
  grandTotal: number;
}

export function computeBillTotals(subtotal: number, discount = 0, tip = 0): BillTotals {
  const safeSub = Math.max(0, Math.round(Number.isFinite(subtotal) ? subtotal : 0));
  const safeDiscount = Math.min(safeSub, Math.max(0, Math.round(Number.isFinite(discount) ? discount : 0)));
  const taxable = Math.max(0, safeSub - safeDiscount);
  // Exact 5% GST rounded to nearest whole rupee, then split 50/50 into 2-decimal CGST + SGST
  // Matches backend OrderService/PaymentService: ₹100 -> ₹5 (₹2.50 + ₹2.50), never ₹6.
  const tax = Math.round(taxable * 0.05);
  const cgst = Number((tax / 2).toFixed(2));
  const sgst = Number((tax - cgst).toFixed(2));
  const safeTip = Math.max(0, Math.round(Number.isFinite(tip) ? tip : 0));
  return {
    subtotal: safeSub,
    discount: safeDiscount,
    taxable,
    cgst,
    sgst,
    tax,
    tip: safeTip,
    grandTotal: taxable + tax + safeTip,
  };
}

export type DietaryType = "VEG" | "EGG" | "NON_VEG";

export function classifyDietaryType(name: string): DietaryType {
  const lower = (name || "").toLowerCase();
  // Check EGG before VEG so dishes like "Egg Fried Rice" or "Egg Dosa" aren't misclassified as VEG
  if (lower.includes("egg") || lower.includes("omelette") || lower.includes("anda")) {
    return "EGG";
  }
  if (
    lower.includes("chicken") ||
    lower.includes("mutton") ||
    lower.includes("nati") ||
    lower.includes("fish") ||
    lower.includes("prawn") ||
    lower.includes("kebab") ||
    lower.includes("keema") ||
    lower.includes("bheja") ||
    lower.includes("chops") ||
    lower.includes("pepper fry")
  ) {
    return "NON_VEG";
  }
  if (
    lower.includes("idli") ||
    lower.includes("dosa") ||
    lower.includes("veg") ||
    lower.includes("paneer") ||
    lower.includes("mushroom") ||
    lower.includes("raita") ||
    lower.includes("salad") ||
    lower.includes("curd") ||
    lower.includes("soda") ||
    lower.includes("buttermilk") ||
    lower.includes("mojito") ||
    lower.includes("gulab") ||
    lower.includes("halwa") ||
    lower.includes("payasa") ||
    lower.includes("water")
  ) {
    return "VEG";
  }
  return "NON_VEG";
}

export function normalizeTableId(raw: string | number | null | undefined, fallback = "T-01"): string {
  const str = String(raw ?? "").trim().toUpperCase();
  if (!str) return fallback;
  const cleaned = str.replace(/^(TABLE\s*|T-?)/i, "").trim();
  const num = parseInt(cleaned, 10);
  if (!Number.isFinite(num) || num <= 0) return fallback;
  return `T-${String(num).padStart(2, "0")}`;
}

export function parseSeatNumber(raw: string | number | null | undefined, fallback = 1): number {
  const num = typeof raw === "number" ? raw : parseInt(String(raw ?? ""), 10);
  if (!Number.isFinite(num) || num <= 0) return fallback;
  return Math.floor(num);
}

export function isDemoPaymentEnabled(): boolean {
  return process.env.NEXT_PUBLIC_ENABLE_DEMO_PAYMENT === "true";
}
