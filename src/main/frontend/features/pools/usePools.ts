import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A member of a pool: a person (personId) or another pool (poolId, the other null), its name, its
 *  share (two decimals), whether retired (a pool never is), and its cut of the pool's pot (two
 *  decimals; a retired or held member's 0.00), null when the pool is not balanced, has no pot, or
 *  every member is retired. A pool that is a member of another has its cut there as its pot; a pool a member of none, the sheet's pot. */
export type PoolMember = {
  personId: number | null;
  poolId: number | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string | null;
  /** The membership's first and last day (yyyy-mm-dd, inclusive), null when open. A member whose
   *  dates leave out the sheet's today is not in the total, the balance or the cuts (cut null). */
  from: string | null;
  to: string | null;
  /** For every period whose to-date is on or before the sheet's today (in the periods' order), the
   *  member's cut as it stood at the end of that period, null when there was none. */
  periodCuts: { period: string; cut: string | null }[];
};
/** A pool: its members in the order added, the total share (a retired member's counting as given) and
 *  whether the total is exactly 100.00. A crew is also shown as a pool (crew true, its id the
 *  crew's), after the pools: the lead and the members at equal shares; members are not added to it
 *  here and it joins no pool. */
export type Pool = {
  id: number;
  name: string;
  members: PoolMember[];
  totalShare: string;
  balanced: boolean;
  crew: boolean;
};

const poolsPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/pools`;
const poolsKey = (sheetId: string) => ['sheet', sheetId, 'pools'];

/** The sheet's pools, in the order they were added, under ['sheet', id, 'pools']. */
export function usePools(sheetId: string) {
  return useQuery({ queryKey: poolsKey(sheetId), queryFn: () => getJson<Pool[]>(poolsPath(sheetId)) });
}

/** Add a pool; a blank name (400) or one already used (409) is refused. */
export function useAddPool(sheetId: string) {
  return useMutation({
    mutationFn: (name: string) => postJson<void>(poolsPath(sheetId), { name }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });
}

/** Add a member, a person or a pool, to a pool; a bad share (400), a person already in it, or a
 *  pool already in one, looping back or nesting more than three deep (409), a date that is not one
 *  or a to-date before the from-date (400) is refused. */
export function useAddPoolMember(sheetId: string, poolId: number) {
  return useMutation({
    mutationFn: (m: { personId: number | null; poolId: number | null; share: string; from: string; to: string }) =>
      postJson<void>(`${poolsPath(sheetId)}/${poolId}/members`, m),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });
}
