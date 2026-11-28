import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

/**
 * A period of the sheet: a name and a from and to date (yyyy-mm-dd), both inclusive. A closed
 * (or soft-closed) period carries the due-total fixed when it was closed, and each person's (by person id) fixed then.
 */
export type Period = {
  id: number;
  name: string;
  from: string;
  to: string;
  closed: boolean;
  closedTotal: string | null;
  personTotals: Record<string, string>;
  /** Each person's carried figure (by person id), fixed when the period was closed (empty while open). */
  personCarried?: Record<string, string>;
  /** Each person's opening balance (by person id), added to their carried figure for the period. */
  personOpenings?: Record<string, string>;
  /** Soft-closed: its figures are fixed (closed is true too), but its claims can still change. */
  soft: boolean;
  /** The most OPEN or PENDING claims a person may have in the period; null: no cap. */
  cap: number | null;
  /** Locked by a steward: it cannot be reopened. */
  locked?: boolean;
};

export const periodsKey = (sheet: string) => ['sheet', sheet, 'periods'] as const;

/** The periods of the active sheet, earliest first. Kept under ['sheet', id]. */
export function usePeriods() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: periodsKey(sheet),
    queryFn: () => getJson<Period[]>(`/api/sheets/${encodeURIComponent(sheet)}/periods`),
    enabled: sheet !== '',
  });
}

/** The period whose dates contain a date (periods never overlap); undefined when none does. */
export function periodOf(periods: Period[], date: string): Period | undefined {
  return periods.find((p) => p.from <= date && date <= p.to);
}

/** The date that places a claim in a period: its due-by as fixed at creation (its date when it has none). */
export function claimPeriodDate(claim: { date: string; dueBy?: string | null }): string {
  return claim.dueBy ?? claim.date;
}
