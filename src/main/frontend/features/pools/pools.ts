import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A member of a pool: a person on the sheet with their share percent (two decimals). `retired`: the person has a
 *  retirement date set, so their share counts as 0.00 toward the pool's total. `cut`: their cut of the sheet's pot
 *  (null: none — the pool is unbalanced or there is no pot). */
export type PoolMember = { personId: number; name: string; share: string; retired: boolean; cut: string | null };

/** A pool: its members in the order added, the total of their shares (a retired member's counting as 0.00), and
 *  whether that total is exactly 100.00. */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const poolsKey = (sheet: string) => ['sheet', sheet, 'pools'] as const;

/** The sheet's pools, in the order they were added. */
export function usePools(sheet: string) {
  return useQuery({
    queryKey: poolsKey(sheet),
    queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheet)}/pools`),
  });
}
