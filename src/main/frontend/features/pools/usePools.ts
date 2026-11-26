import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A member of a pool: a person of the sheet with a share percent (two decimals). */
export type PoolMemberView = { id: number; personId: number; name: string; share: string; retired: boolean };

/** One of the sheet's pools: a trimmed name (once per sheet), its members in the order they were added, the
 *  total share (a retired member's counting as 0.00) and whether that total is exactly 100.00. */
export type PoolView = { id: number; name: string; members: PoolMemberView[]; totalShare: string; balanced: boolean };

export const poolsKey = (sheetId: string) => ['sheet', sheetId, 'pools'] as const;

// The sheet's pools, by name. Keyed under the sheet, so re-loading the sheet re-reads them.
export function usePools(sheetId: string) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<PoolView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`),
  });
}
