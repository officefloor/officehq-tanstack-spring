import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A member of a pool: a person of the sheet with a share percent (two decimals), and their cut of the sheet's
 *  pot (two decimals; null when the pool is not balanced or the sheet has no pot). */
export type PoolMemberView = { id: number; personId: number; name: string; share: string; retired: boolean; cut: string | null };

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
