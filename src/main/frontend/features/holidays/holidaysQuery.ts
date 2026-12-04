import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A holiday on the sheet: its date (yyyy-MM-dd). A claim's due-by is moved past the holidays on
 *  the sheet; adding one re-fixes every live (not SETTLED or VOID) claim's due-by on or after it. */
export type Holiday = { id: number; date: string };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const holidaysKey = (sheetId: string) => [...sheetKey(sheetId), 'holidays'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/holidays`;

/** The sheet's holidays, by date. */
export function useHolidays(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: holidaysKey(sheetId),
    queryFn: () => getJson<Holiday[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Add a holiday; the server refuses (409) a date already on the list. */
export function addHoliday(sheetId: string, date: string, user: string) {
  return postJson<Holiday>(base(sheetId), { date }, user);
}
