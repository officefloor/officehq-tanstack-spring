import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A pool's member; `share` is a two-decimal string ("50.00"). A retired member's share counts as 0.00. */
export type PoolMember = { personId: number; name: string; share: string; retired: boolean };

/** One of the sheet's pools; balanced when `totalShare` is exactly "100.00". */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean };

export const poolsKey = (sheetId: string) => ['sheet', sheetId, 'pools'] as const;

/** The sheet's pools, in the order they were added. */
export function usePools(sheetId: string) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`),
  });
}
