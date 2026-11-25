import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * One of the sheet's periods: a name and a from and to date (yyyy-mm-dd), both inclusive. A closed
 * period keeps the due-total fixed when it was closed (`closedTotal`, a two-decimal string).
 */
export type Period = { id: number; name: string; from: string; to: string; closed: boolean; closedTotal: string | null };

export const periodsKey = (sheetId: string) => ['sheet', sheetId, 'periods'] as const;

/** The sheet's periods, earliest first. */
export function usePeriods(sheetId: string) {
  return useQuery({
    queryKey: periodsKey(sheetId),
    queryFn: () => getJson<Period[]>(`/api/sheets/${encodeURIComponent(sheetId)}/periods`),
  });
}

/** The period whose dates contain the date (yyyy-mm-dd), or undefined when none does. */
export function periodOf(periods: Period[] | undefined, date: string): Period | undefined {
  return periods?.find((p) => p.from <= date && date <= p.to);
}
