import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const descendantsKey = (sheet: string) => ['sheet', sheet, 'descendants'] as const;

/** The sheet's descendants: the sheets naming it as their parent, theirs, and so on; nearest first. */
export function useDescendants(sheet: string) {
  return useQuery({
    queryKey: descendantsKey(sheet),
    queryFn: () => getJson<string[]>(`/api/sheets/${encodeURIComponent(sheet)}/descendants`),
  });
}
