import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One of the sheet's holidays: a date (YYYY-MM-DD), at most once per sheet. */
export type HolidayView = { id: number; date: string };

export const holidaysKey = (sheetId: string) => ['sheet', sheetId, 'holidays'] as const;

// The sheet's holidays, by date. Keyed under the sheet, so re-loading the sheet re-reads them.
export function useHolidays(sheetId: string) {
  return useQuery({
    queryKey: holidaysKey(sheetId),
    queryFn: () => getJson<HolidayView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/holidays`),
  });
}
