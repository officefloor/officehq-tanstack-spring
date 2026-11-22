import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** A pool member: a person (personId) or another pool (pool, its name), its share percent (two
 *  decimals), whether retired (a pool never is), and its cut of the pool's pot (two decimals; blank
 *  when the pool is unbalanced or has no pot). A pool that is a member of another has its cut there
 *  as its pot; one that is a member of none has the sheet's pot. */
export type PoolMember = {
  personId: number | null;
  pool: string | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string;
};
/** A pool: its members, and its total share (a retired member counts 0.00); balanced at exactly 100.00. */
export type Pool = { name: string; totalShare: string; balanced: boolean; members: PoolMember[] };

/** Query key for the sheet's pools; under sheetKey, so a re-load re-reads it. */
export const poolsKey = (sheet: string) => [...sheetKey(sheet), 'pools'] as const;

export const poolsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/pools`;

export const poolMembersPath = (sheet: string, pool: string) =>
  `${poolsPath(sheet)}/${encodeURIComponent(pool)}/members`;

/** Chains of pools inside one another are at most this many deep. */
export const MAX_POOL_DEPTH = 3;

/** A member select value naming a pool. */
export const POOL_PREFIX = 'pool:';

/** A share as typed: a percent with at most two decimals. */
export const SHARE = /^\d{1,3}(\.\d{1,2})?$/;

/** The sheet's pools, in the order they were added. */
export function usePools(sheet: string) {
  return useQuery({
    queryKey: poolsKey(sheet),
    queryFn: () => getJson<Pool[]>(poolsPath(sheet)),
  });
}
