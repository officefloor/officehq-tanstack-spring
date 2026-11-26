import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * A period as the store holds it: a name unique on the sheet, and inclusive from and to dates
 * (YYYY-MM-DD). A closed period carries the due-total fixed when it was closed.
 */
export type PeriodView = {
  id: number;
  name: string;
  from: string;
  to: string;
  closed: boolean;
  closedTotal: string | null;
};

export const periodsKey = (sheetId: string) => ['sheet', sheetId, 'periods'] as const;

// The sheet's periods, by from-date. Keyed under the sheet, so re-loading the sheet re-reads them.
export function usePeriods(sheetId: string) {
  return useQuery({
    queryKey: periodsKey(sheetId),
    queryFn: () => getJson<PeriodView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`),
  });
}

/** The period whose dates contain the date, or undefined when none does (periods never overlap). */
export function periodOf(periods: PeriodView[] | undefined, date: string): PeriodView | undefined {
  return (periods ?? []).find((p) => p.from <= date && date <= p.to);
}
