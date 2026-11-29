import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { liveKey, useLiveReads } from '../../api/liveReads';

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const descendantsKey = (sheet: string) => ['sheet', sheet, 'descendants'] as const;

/** The sheet's descendants: the sheets naming it as their parent, theirs, and so on; nearest first. */
export function useDescendants(sheet: string) {
  const live = useLiveReads();
  return useQuery({
    queryKey: liveKey(descendantsKey(sheet), live),
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/descendants`, live),
  });
}
