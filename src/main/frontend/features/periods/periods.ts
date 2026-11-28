import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A period of the sheet: a name unique on the sheet, from and to dates (YYYY-MM-DD) both inclusive; once closed, its
 *  due-total fixed at that moment (null while open). */
export type Period = { id: number; name: string; from: string; to: string; closed: boolean; closedTotal: string | null };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const periodsKey = (sheet: string) => ['sheet', sheet, 'periods'] as const;

/** The sheet's periods, by from-date. */
export function usePeriods(sheet: string) {
  return useQuery({
    queryKey: periodsKey(sheet),
    queryFn: () => getJson<Period[]>(`/api/sheets/${encodeURIComponent(sheet)}/periods`),
  });
}

/** The period whose dates contain `date`, or undefined when none does (periods never overlap). */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return (periods ?? []).find((p) => p.from <= date && date <= p.to);
}
