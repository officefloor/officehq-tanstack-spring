import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A pool member: the person, their share percent (two decimals), and whether they have a
 *  retirement date set (their share then counts 0.00 toward the pool's total), and their cut of the
 *  sheet's pot (two decimals), or null when the pool is not balanced or there is no pot. */
export type PoolMember = { personId: number; name: string; share: string; retired: boolean; cut: string | null };

/** A pool: its name, its total share (two decimals), whether that total is exactly 100.00, and its
 *  members in the order they were added. */
export type Pool = { name: string; totalShare: string; balanced: boolean; members: PoolMember[] };

/** The query key for the sheet's pools; loading the sheet resets everything under ['sheet', id]. */
export const poolsKey = (sheetId: string) => ['sheet', sheetId, 'pools'] as const;

/** The sheet's pools, by name. */
export function usePools(sheetId: string) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`),
  });
}

/** A share percent as typed: digits with up to two decimals. */
export const SHARE = /^\d+(\.\d{1,2})?$/;
