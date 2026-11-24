import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** One of the sheet's holidays: a date (YYYY-MM-DD), at most once per sheet. A claim's due-by,
 *  fixed when the claim is created, is moved past the holidays on the sheet then (by the server). */
export type Holiday = { id: number; date: string };

/** Under the sheet's key, so loading the sheet re-reads its holidays. */
export const holidaysKey = (sheetId: string) => [...sheetKey(sheetId), 'holidays'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/holidays`;

/** Adds a holiday; the server refuses a blank date and a date already on the list. */
export function addHoliday(sheetId: string, date: string, user: string): Promise<Holiday> {
  return postJson<Holiday>(base(sheetId), { date: date.trim() === '' ? null : date.trim() }, asUser(user));
}

/** The sheet's holidays in date order. */
export function useHolidays(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: holidaysKey(sheetId),
    queryFn: () => getJson<Holiday[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}
