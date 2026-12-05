import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A member of a pool: a person (`personId`) or another pool (`poolId`), with its share percent
 *  (two decimals). A retired member's share counts toward the pool's total as given. `cut` is their
 *  cut of the pool's pot (two decimals; 0.00 for a retired or held member, whose share is spread over
 *  the members with a cut), null when the pool is unbalanced, has no pot, or every member is retired. A pool's pot
 *  is the sheet's pot, or, for a pool that is a member of another, its cut there. */
export type PoolMember = {
  personId: number | null;
  poolId: number | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string | null;
  /** A person with a hold in force on the sheet's today: their cut is 0.00, their share spread over
   *  the members with a cut. */
  held: boolean;
  /** The membership's from-date and to-date (yyyy-mm-dd, inclusive), null when not given. */
  from: string | null;
  to: string | null;
  /** Whether the membership's dates include the sheet's today. A member that is not current is left
   *  out entirely: not in the total share, not in the balance, no cut (`cut` is null). */
  current: boolean;
  /** For every period whose to-date is on or before the sheet's today (by from-date), the member's
   *  cut as it stood at the end of that period, with that day as the sheet's today (null: none). */
  history: { period: string; cut: string | null }[];
};

/** A pool on the sheet, with its members (in the order added), total share and whether it is
 *  balanced (the total is exactly 100.00). A crew is also a pool (`crew` true, `id` the crew's id),
 *  listed after the pools: its lead and members at equal shares of 100.00 (the remainder on the
 *  lead), sharing out the sheet's pot. Its members follow the crew; none are added to it here. */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean; crew: boolean };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const poolsKey = (sheetId: string) => [...sheetKey(sheetId), 'pools'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/pools`;

/** The sheet's pools, in the order they were added, then its crews as pools. */
export function usePools(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<Pool[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Add a pool; the server refuses (422) a blank name and (409) one already taken by a pool or a crew. */
export function addPool(sheetId: string, name: string, user: string) {
  return postJson<{ id: number; name: string }>(base(sheetId), { name }, user);
}

/** Add a person, or another pool, to a pool with a share; the server refuses (422) a bad share,
 *  (409) a person already in the pool, and (409) a pool already a member of one, one that would
 *  contain itself, or a chain of pools more than three deep; (422) a to-date before the from-date.
 *  Blank dates are sent as '' (no date). */
export function addPoolMember(
  sheetId: string,
  poolId: number,
  member: { personId: number } | { poolId: number },
  share: string,
  dates: { from: string; to: string },
  user: string,
) {
  return postJson<void>(`${base(sheetId)}/${poolId}/members`, { ...member, share, ...dates }, user);
}
