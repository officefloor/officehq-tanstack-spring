import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export const descendantsKey = (sheetId: string) => ['sheet', sheetId, 'descendants'] as const;

/**
 * The ids of the sheet's descendants: the sheets naming it as their parent, their children, and so on.
 * The tree is not dated (a sheet's parent is as it stands now), so this always reads the store as it
 * stands now, whatever the as-of date: each sheet's own figures are then read as of the date.
 */
export function useDescendants(sheetId: string) {
  return useQuery({
    queryKey: [...descendantsKey(sheetId), 'live'],
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/descendants`, { live: true }),
  });
}
