import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

/** The sheet: its today, its clerk limit (two decimals; null: no limit), its floor (two decimals), its terms (days), its late percent (two decimals) and its policy date (null: the sheet's today) and each grade's own terms (null: the sheet's terms). */
export type SheetInfo = { id: string; today: string; clerkLimit: string | null; floor: string; terms: number; latePct: string; policyDate: string | null; periodNumberingFrom: string | null; gradeTerms: Record<string, number | null>; cap: string | null };

export const sheetInfoKey = (sheet: string) => ['sheet', sheet, 'info'] as const;

/**
 * The active sheet as the store holds it, including its today. Any feature that needs a date
 * (a default date, a date-dependent decision) reads the sheet's today from here, never the real
 * clock. Kept under ['sheet', id] so loading the sheet re-reads it.
 */
export function useSheetInfo() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: sheetInfoKey(sheet),
    queryFn: () => getJson<SheetInfo>(`/api/sheets/${encodeURIComponent(sheet)}`),
    enabled: sheet !== '',
  });
}

/** The active sheet's floor (two decimals): a claim's live due is at least it; '' until read. */
export function useSheetFloor(): string {
  return useSheetInfo().data?.floor ?? '';
}

/** The active sheet's today (yyyy-mm-dd), or '' until it has been read. */
export function useSheetToday(): string {
  return useSheetInfo().data?.today ?? '';
}

/** The active sheet's terms in days (a claim's due-by is its date plus them), or undefined until read. */
export function useSheetTerms(): number | undefined {
  return useSheetInfo().data?.terms;
}

/**
 * What a late charge (and a claim's rounding) needs: the sheet's late percent (two decimals), its
 * terms (days), its today and its policy date in force (yyyy-mm-dd; the sheet's today when none is
 * set) — a claim rounding by a date before it rounds half up, else half to even — and the sheet's cap
 * (two decimals; null: none): a person's due-total is at most it.
 */
export type Late = { pct: string; terms: number; today: string; policy: string; cap?: string | null };

/** The active sheet's late charge settings, or undefined until read. */
export function useSheetLate(): Late | undefined {
  const data = useSheetInfo().data;
  return data ? { pct: data.latePct, terms: data.terms, today: data.today, policy: data.policyDate ?? data.today, cap: data.cap } : undefined;
}
