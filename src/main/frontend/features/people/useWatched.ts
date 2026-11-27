import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

// Keyed under the sheet, so re-loading the sheet re-reads who the signed-in user watches.
export const watchedKey = (sheetId: string, user: string) => ['sheet', sheetId, 'watched', user] as const;

/** The ids of the people the signed-in user watches on this sheet. */
export function useWatched(sheetId: string, user: string) {
  return useQuery({
    queryKey: watchedKey(sheetId, user),
    queryFn: () =>
      getJson<number[]>(
        `/api/sheets/${encodeURIComponent(sheetId)}/people/watched?user=${encodeURIComponent(user)}`,
      ),
  });
}
