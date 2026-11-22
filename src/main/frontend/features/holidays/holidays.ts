import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** Query key for the sheet's holidays; under sheetKey, so a re-load re-reads it. */
export const holidaysKey = (sheet: string) => [...sheetKey(sheet), 'holidays'] as const;

export const holidaysPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/holidays`;

/** The sheet's holidays (YYYY-MM-DD), earliest first. */
export function useHolidays(sheet: string) {
  return useQuery({
    queryKey: holidaysKey(sheet),
    queryFn: () => getJson<string[]>(holidaysPath(sheet)),
  });
}
