import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One holiday on the sheet. */
export type Holiday = { date: string };

/** The query key for the sheet's holidays; loading the sheet resets everything under ['sheet', id]. */
export const holidaysKey = (sheetId: string) => ['sheet', sheetId, 'holidays'] as const;

/** The sheet's holidays, earliest first. */
export function useHolidays(sheetId: string) {
  return useQuery({
    queryKey: holidaysKey(sheetId),
    queryFn: () => getJson<Holiday[]>(`/api/sheets/${encodeURIComponent(sheetId)}/holidays`),
  });
}
