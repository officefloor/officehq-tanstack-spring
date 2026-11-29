import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A member of a pool: a person on the sheet (personId), or another pool (`pool`: its name; personId null), with its
 *  share percent (two decimals). `retired`: the person has a retirement date set, their share counts toward the pool's
 *  total as given, but they get no cut. `cut`: its cut of the pool's pot — the sheet's pot for a pool in no pool, else the pool's cut in
 *  the pool above (null: none — the pool is unbalanced or has no pot; 0.00 for a retired person, or one with a hold in
 *  force on the sheet's today, whose share is spread over the members with a cut; none for any member when every member in force is retired). */
export type PoolMember = {
  personId: number | null;
  pool: string | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string | null;
  /** The membership's from- and to-dates (null: unbounded on that side). Out of force on the sheet's today, the member
   *  is left out: not in the total share, and no cut. */
  from: string | null;
  to: string | null;
  /** For every period whose to-date is on or before the sheet's today (by from-date): the member's cut as it stood at
   *  the end of that period (null: none then). */
  history: { period: string; cut: string | null }[];
};

/** A member's key: the person's id, or pool-<name> for a pool. */
export const memberKey = (m: PoolMember) => (m.pool != null ? `pool-${m.pool}` : String(m.personId));

/** A pool: its members in the order added, the total of their shares (a retired member's included as given), and
 *  whether that total is exactly 100.00. `crew`: a crew's pool — its lead and members at equal shares (the remainder
 *  on the lead), listed after the pools; members are added to it through the crew, not the pool. */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean; crew: boolean };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const poolsKey = (sheet: string) => ['sheet', sheet, 'pools'] as const;

/** The sheet's pools, in the order they were added, then its crews as pools. */
export function usePools(sheet: string) {
  return useQuery({
    queryKey: poolsKey(sheet),
    queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheet)}/pools`),
  });
}
