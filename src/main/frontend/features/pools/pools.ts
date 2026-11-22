import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** A pool member: the person, their share percent (two decimals), whether they are retired, and
 *  their cut of the sheet's pot (two decimals; blank when the pool is unbalanced or there is no pot). */
export type PoolMember = { personId: number; name: string; share: string; retired: boolean; cut: string };
/** A pool: its members, and its total share (a retired member counts 0.00); balanced at exactly 100.00. */
export type Pool = { name: string; totalShare: string; balanced: boolean; members: PoolMember[] };

/** Query key for the sheet's pools; under sheetKey, so a re-load re-reads it. */
export const poolsKey = (sheet: string) => [...sheetKey(sheet), 'pools'] as const;

export const poolsPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/pools`;

export const poolMembersPath = (sheet: string, pool: string) =>
  `${poolsPath(sheet)}/${encodeURIComponent(pool)}/members`;

/** A share as typed: a percent with at most two decimals. */
export const SHARE = /^\d{1,3}(\.\d{1,2})?$/;

/** The sheet's pools, in the order they were added. */
export function usePools(sheet: string) {
  return useQuery({
    queryKey: poolsKey(sheet),
    queryFn: () => getJson<Pool[]>(poolsPath(sheet)),
  });
}
