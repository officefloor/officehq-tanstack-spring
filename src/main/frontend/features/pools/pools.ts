import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';
import { hundredths } from '../rates/rates';

/** A person, or another pool (memberPoolId), in a pool with a share percent (two decimals). A
 *  retired member's share counts toward the pool's total but is left out of the cuts (spread over the
 *  other members in proportion to their shares). */
export type PoolMember = { id: number; personId: number | null; memberPoolId: number | null; name: string;
  share: string; retired: boolean;
  /** Its cut of the pool's pot (the sheet's pot for a pool that is a member of none, else its cut in
   *  the pool above), two decimals; null when the pool is unbalanced or has no pot. */
  cut: string | null;
  /** The membership's from-date and to-date (yyyy-mm-dd; null: none), and whether they include the
   *  sheet's today (a member they do not is left out: no share counted, no cut). */
  from: string | null; to: string | null; active: boolean;
  /** Its cut as it stood at the end of each period whose to-date is on or before the sheet's today,
   *  by period name (null: none then). */
  cuts: Record<string, string | null> };

/** One of the sheet's pools: a unique trimmed name, its members, the total of their counted
 *  shares, and whether that total is exactly 100.00. A crew is also a pool (crew: true), after the
 *  stored pools: its lead and members at equal shares; it takes no members here and is in no pool. */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean;
  crew: boolean;
  /** The names of the periods whose to-date is on or before the sheet's today, in date order. */
  periods: string[] };

/** Under the sheet's key, so loading the sheet re-reads its pools. */
export const poolsKey = (sheetId: string) => [...sheetKey(sheetId), 'pools'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/pools`;

/** Adds a pool; the server trims the name and refuses a blank one and one already taken. */
export function addPool(sheetId: string, name: string, user: string): Promise<unknown> {
  return postJson(base(sheetId), { name }, asUser(user));
}

/** Adds a person or another pool to a pool; the server refuses a bad share, a person already in the
 *  pool, a pool already in a pool, containing itself, or making a chain more than three deep, a bad date,
 *  and a to-date before the from-date. */
export function addPoolMember(sheetId: string, poolId: number,
  member: { personId: number } | { memberPoolId: number }, share: string, user: string,
  dates: { from: string; to: string } = { from: '', to: '' }): Promise<unknown> {
  return postJson(`${base(sheetId)}/${poolId}/members`, { ...member, share, from: dates.from, to: dates.to },
    asUser(user));
}

/** Reads the sheet's pools from the store, in the order they were added. */
export function fetchPools(sheetId: string, user: string): Promise<Pool[]> {
  return getJson<Pool[]>(base(sheetId), asUser(user));
}

/** The sheet's pools in the order they were added. */
export function usePools(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => fetchPools(sheetId, user),
    enabled: sheetId !== '' && user !== '',
  });
}

/** A person's cut total in hundredths: their cuts across every pool they are a member of, added up
 *  (a pool that shows no cut, being unbalanced or without a pot, adds nothing). */
export function personCutCents(pools: Pool[], personId: number): bigint {
  let cents = 0n;
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.personId === personId && m.cut != null) cents += hundredths(m.cut);
    }
  }
  return cents;
}
