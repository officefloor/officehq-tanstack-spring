import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** One snapshot line: written for a person when the sheet's today changed, with the day being left
 *  (yyyy-MM-dd) and their due-total then, as shown (e.g. '1.00' or 'n/a'). */
export type Snapshot = { personId: number; day: string; dueTotal: string };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const snapshotsKey = (sheetId: string) => [...sheetKey(sheetId), 'snapshots'] as const;

/** Every snapshot line of the sheet, oldest first. */
export function useSnapshots(sheetId: string, user: string) {
  return useQuery({
    queryKey: snapshotsKey(sheetId),
    queryFn: () => getJson<Snapshot[]>(`/api/sheets/${encodeURIComponent(sheetId)}/snapshots`, user),
    enabled: sheetId !== '' && user !== '',
  });
}
