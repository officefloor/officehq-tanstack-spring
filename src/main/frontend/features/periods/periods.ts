import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A period on the sheet: a unique name and an inclusive from and to date (yyyy-mm-dd); a closed
 *  period carries the due-total fixed when it was closed (two decimals), null while open, and each
 *  person's due-total and carried figure for it fixed then, by person id (empty while open). */
export type Period = {
  id: number;
  name: string;
  from: string;
  to: string;
  closed: boolean;
  /** Soft-closed: its figures are fixed (as a close does) but its claims may still change. */
  soft: boolean;
  closedTotal: string | null;
  personTotals: Record<string, string>;
  /** Each person's carried figure fixed at closing or soft-closing, by person id (empty while open). */
  personCarried: Record<string, string>;
  /** Each person's opening balance for the period (counted in their carried figure), by person id. */
  personOpenings?: Record<string, string>;
  /** The most OPEN or PENDING claims a person may have in the period; null for no cap. */
  cap: number | null;
  /** Locked by a steward: it cannot be reopened while locked. */
  locked?: boolean;
};

/** The query key for the sheet's periods; loading the sheet resets everything under ['sheet', id]. */
export const periodsKey = (sheetId: string) => ['sheet', sheetId, 'periods'] as const;

/** The sheet's periods, earliest first. */
export function usePeriods(sheetId: string) {
  return useQuery({
    queryKey: periodsKey(sheetId),
    queryFn: () => getJson<Period[]>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`),
  });
}

/** The period whose dates contain a day (yyyy-mm-dd compares as text), or undefined for none. */
export function periodOf(periods: Period[], day: string): Period | undefined {
  return periods.find((p) => p.from <= day && day <= p.to);
}
