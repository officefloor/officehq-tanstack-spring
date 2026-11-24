import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** A person in a pool with their share percent (two decimals). A retired member's share counts
 *  0.00 toward the pool's total. */
export type PoolMember = { id: number; personId: number; name: string; share: string; retired: boolean;
  /** Their cut of the sheet's pot, two decimals; null when the pool is unbalanced or there is no pot. */
  cut: string | null };

/** One of the sheet's pools: a unique trimmed name, its members, the total of their counted
 *  shares, and whether that total is exactly 100.00. */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean };

/** Under the sheet's key, so loading the sheet re-reads its pools. */
export const poolsKey = (sheetId: string) => [...sheetKey(sheetId), 'pools'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/pools`;

/** Adds a pool; the server trims the name and refuses a blank one and one already taken. */
export function addPool(sheetId: string, name: string, user: string): Promise<unknown> {
  return postJson(base(sheetId), { name }, asUser(user));
}

/** Adds a person to a pool; the server refuses a bad share and a person already in the pool. */
export function addPoolMember(sheetId: string, poolId: number, personId: number, share: string, user: string): Promise<unknown> {
  return postJson(`${base(sheetId)}/${poolId}/members`, { personId, share }, asUser(user));
}

/** The sheet's pools in the order they were added. */
export function usePools(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<Pool[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}
