import { useQuery } from '@tanstack/react-query';
import { getJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
// Watching is per user, so the signed-in name is part of the key.
export const watchesKey = (sheetId: string, user: string) => [...sheetKey(sheetId), 'watches', user] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

/** The ids of the people the signed-in user watches on the sheet. */
export function useWatches(sheetId: string, user: string) {
  return useQuery({
    queryKey: watchesKey(sheetId, user),
    queryFn: () => getJson<number[]>(`${base(sheetId)}/watches`, user),
    enabled: sheetId !== '' && user !== '',
  });
}

/** Start (true) or stop (false) watching the person as the signed-in user. */
export function putWatch(sheetId: string, personId: number, watched: boolean, user: string) {
  return putJson<{ personId: number; watched: boolean }>(
    `${base(sheetId)}/people/${personId}/watch`,
    { watched },
    user,
  );
}
