import { useLiveReads } from '../../api/liveReads';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export const descendantsKey = (sheetId: string) => ['sheet', sheetId, 'descendants'] as const;

/** The ids of the sheet's descendants: the sheets naming it as their parent, their children, and so on. */
export function useDescendants(sheetId: string) {
  const { live, suffix } = useLiveReads();
  return useQuery({
    queryKey: [...descendantsKey(sheetId), ...suffix],
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheetId)}/descendants`, { live }),
  });
}
