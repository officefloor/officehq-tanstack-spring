import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A member of a pool: a person of the sheet (personId) or another pool (memberPool, its name), with a share
 *  percent (two decimals), and its cut of the pool's pot (two decimals; null when the pool is not balanced or has
 *  no pot). A pool's pot is the sheet's pot, or, for a pool that is a member of another, its cut there. */
export type PoolMemberView = {
  id: number;
  personId: number | null;
  memberPool: string | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string | null;
  /** The membership's dates (inclusive, ISO; null: open-ended). A member whose dates do not include the
   *  sheet's today is left out: not in the total share, not in the balance, no cut (null). */
  from: string | null;
  to: string | null;
};

/** One of the sheet's pools: a trimmed name (once per sheet, never a crew's), or a crew as a pool (its id
 *  negative: minus the crew's; the lead then the members at equal shares, the remainder on the lead); its
 *  members in the order they were added, the total share (a retired member's counting as given) and whether that total is exactly 100.00. */
export type PoolView = { id: number; name: string; members: PoolMemberView[]; totalShare: string; balanced: boolean };

export const poolsKey = (sheetId: string) => ['sheet', sheetId, 'pools'] as const;

// The sheet's pools, by name. Keyed under the sheet, so re-loading the sheet re-reads them.
export function usePools(sheetId: string) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<PoolView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`),
  });
}
