import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A member of a pool: the person, their share (two decimals), whether they are retired, and their
 *  cut of the sheet's pot (two decimals; a retired member's 0.00), null when the pool is not
 *  balanced or there is no pot. */
export type PoolMember = { personId: number; name: string; share: string; retired: boolean; cut: string | null };
/** A pool: its members in the order added, the total share (a retired member's counting 0.00) and
 *  whether the total is exactly 100.00. */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean };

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

/** Add a member to a pool; a bad share (400) or a person already in it (409) is refused. */
export function useAddPoolMember(sheetId: string, poolId: number) {
  return useMutation({
    mutationFn: (m: { personId: number | null; share: string }) =>
      postJson<void>(`${poolsPath(sheetId)}/${poolId}/members`, m),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: poolsKey(sheetId) });
    },
  });
}
