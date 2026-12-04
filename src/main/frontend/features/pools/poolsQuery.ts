import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A member of a pool: a person with their share percent (two decimals). A retired member's share
 *  counts as 0.00 toward the pool's total. `cut` is their cut of the sheet's pot (two decimals), null
 *  when the pool is unbalanced or there is no pot. */
export type PoolMember = { personId: number; name: string; share: string; retired: boolean; cut: string | null };

/** A pool on the sheet, with its members (in the order added), total share and whether it is
 *  balanced (the total is exactly 100.00). */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const poolsKey = (sheetId: string) => [...sheetKey(sheetId), 'pools'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/pools`;

/** The sheet's pools, in the order they were added. */
export function usePools(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<Pool[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Add a pool; the server refuses (422) a blank name and (409) one already taken. */
export function addPool(sheetId: string, name: string, user: string) {
  return postJson<{ id: number; name: string }>(base(sheetId), { name }, user);
}

/** Add a person to a pool with a share; the server refuses (422) a bad share and (409) a person
 *  already in the pool. */
export function addPoolMember(sheetId: string, poolId: number, personId: number, share: string, user: string) {
  return postJson<void>(`${base(sheetId)}/${poolId}/members`, { personId, share }, user);
}
