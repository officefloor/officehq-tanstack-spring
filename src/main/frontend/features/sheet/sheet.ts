import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

/** The sheet: its today, its clerk limit (two decimals; null: no limit), its floor (two decimals) and its terms (days). */
export type SheetInfo = { id: string; today: string; clerkLimit: string | null; floor: string; terms: number };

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
