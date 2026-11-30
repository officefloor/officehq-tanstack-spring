import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A pool member: the person (null for another pool that is a member, named in memberPool), their name, their share percent with two decimals, and whether they are
 *  retired (a retired member's share counts toward the pool's total, but they get no cut: it is spread over the others). */
export type PoolMember = { personId: number | null; memberPool: string | null; name: string; share: string; retired: boolean;
  /** Their cut of the pool's pot (two decimals): the sheet's pot for a pool that is a member of none,
   *  else its cut in the pool above; '' when the pool is unbalanced or has no pot. */
  cut: string;
  /** The membership's from- and to-date (inclusive), null when not set; outside them the member is
   *  left out of the total, the balance and the cuts. */
  from: string | null; to: string | null;
  /** Their cut at the end of each period whose to-date is on or before the sheet's today (by period
   *  name, in from-date order): the pool, its members, the pot and the holds as they were then; ''
   *  when there was none. */
  history: Record<string, string> };

/** A pool: its name, its members in the order they joined, the total of its counted shares (two
 *  decimals), whether that total is exactly 100.00, and whether it is a crew (listed after the
 *  sheet's own pools: its lead and members at equal shares, kept from the crew, so no member is added
 *  to it here and it is not a member of another pool). */
export type Pool = { name: string; members: PoolMember[]; totalShare: string; balanced: boolean; crew: boolean };

/** A share percent as the member form takes it: more than 0.00, at most 100.00, up to two decimals. */
export const SHARE = /^\d{1,3}(\.\d{1,2})?$/;

export function validShare(share: string): boolean {
  if (!SHARE.test(share)) return false;
  const n = Number(share);
  return n > 0 && n <= 100;
}

const poolsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/pools`;

/** The sheet's pools, in the order they were added. */
export function usePools(sheet: string) {
  return useQuery({
    queryKey: ['pools', sheet],
    queryFn: () => getJson<Pool[]>(poolsPath(sheet)),
  });
}

/** Add a pool (its name trimmed); a blank name, one the sheet already has, or a crew's name is refused. */
export function useAddPool(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (name: string) => postJson<{ name: string }>(poolsPath(sheet), { user, name }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['pools', sheet] }),
  });
}

/** Add a member to the pool with a share: a person (personId) or another pool (memberPool), with an
 *  optional from- and to-date (a to-date before the from-date is refused). A person already in it, a bad share, or a pool that cannot nest there is refused. */
export function useAddPoolMember(sheet: string, pool: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (m: { personId?: number; memberPool?: string; share: string; from?: string; to?: string }) =>
      postJson<void>(`${poolsPath(sheet)}/members`, { user, pool, ...m }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['pools', sheet] }),
  });
}
