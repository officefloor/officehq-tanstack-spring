import { useQuery } from '@tanstack/react-query';
import { getJson, getJsonAsOf } from '../../api/http';
import { sheetKey } from '../session/session';
import type { Person } from '../people/people';

/** A pool member: a person (personId) or another pool (pool, its name), its share percent (two
 *  decimals), whether retired (a pool never is), and its cut of the pool's pot (two decimals; blank
 *  when the pool is unbalanced or has no pot). A pool that is a member of another has its cut there
 *  as its pot; one that is a member of none has the sheet's pot. A membership may carry a from-date
 *  and a to-date (null: none); `current` is whether they include the sheet's today — a member that is
 *  not current is left out of the pool entirely (no share counted, no cut). `fixedCuts`: the member's
 *  cut fixed when a period was closed or soft-closed, by period id ('' for none then); a period that is
 *  open again has none. */
export type PoolMember = {
  personId: number | null;
  pool: string | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string;
  from: string | null;
  to: string | null;
  current: boolean;
  fixedCuts: Record<string, string>;
};
/** A pool: its members, and its total share (a retired member counts as given); balanced at exactly 100.00.
 *  `crew`: the pool is a crew's (its lead and members at equal shares) — its members are the crew's, so
 *  none is added here, and it is not a member of another pool. */
export type Pool = { name: string; totalShare: string; balanced: boolean; members: PoolMember[]; crew: boolean };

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

/** Query key for the sheet's pools as they stood at the end of a date; under poolsKey. */
export const poolsAsOfKey = (sheet: string, date: string) => [...poolsKey(sheet), 'asof', date] as const;

/** The sheet's pools as they stood at the end of the date, with the date as the sheet's today. */
export function usePoolsAsOf(sheet: string, date: string) {
  return useQuery({
    queryKey: poolsAsOfKey(sheet, date),
    queryFn: () => getJsonAsOf<Pool[]>(poolsPath(sheet), date),
  });
}

/**
 * A member's cut as its pool showed it at the end of a date (the pools as they stood then): '' when
 * the pool or the member was not there, the pool showed no cuts, or the member was out of its dates.
 */
export function cutAsOf(pools: Pool[] | undefined, poolName: string, member: PoolMember): string {
  const pool = pools?.find((p) => p.name === poolName);
  if (!pool || !pool.balanced) return '';
  const m = pool.members.find((x) =>
    member.pool !== null ? x.pool === member.pool : x.pool === null && x.personId === member.personId,
  );
  return m && m.current ? m.cut : '';
}

/** Hundredths from a two-decimal figure (a share or a cut). */
export const hundredths = (value: string) => Math.round(Number(value) * 100);

/** A member's retirement as the people list now has it (so retiring someone shows at once), else as the pool had it. */
export function memberRetired(m: PoolMember, people: Person[] | undefined): boolean {
  if (m.pool !== null) return false;
  const p = people?.find((x) => x.id === m.personId);
  return p ? p.retiredFrom !== null : m.retired;
}

/** A pool's total share in hundredths of a percent, a member out of its dates counting nothing (a retired
 *  member's share counts as given). */
export function poolTotal(pool: Pool, _people?: Person[] | undefined): number {
  return pool.members.reduce((t, m) => t + (!m.current ? 0 : hundredths(m.share)), 0);
}

/** Whether a pool shows its cuts: the server's cuts, only while the pool is still balanced here too. */
export function cutsShown(pool: Pool, people: Person[] | undefined): boolean {
  return pool.balanced && poolTotal(pool, people) === 10000;
}

/**
 * Each person's cut total in cents: their cuts across every pool they are a member of, as shown
 * (a pool that shows no cuts adds nothing).
 */
export function cutTotals(pools: Pool[], people: Person[] | undefined): Map<number, number> {
  const out = new Map<number, number>();
  for (const pool of pools) {
    if (!cutsShown(pool, people)) continue;
    for (const m of pool.members) {
      if (m.personId === null || m.cut === '') continue;
      out.set(m.personId, (out.get(m.personId) ?? 0) + hundredths(m.cut));
    }
  }
  return out;
}

/** Figures in cents added up, leaving out the single highest and lowest when there are three or more. */
export function trimmedCents(values: number[]): number {
  const sum = values.reduce((a, b) => a + b, 0);
  return values.length >= 3 ? sum - Math.max(...values) - Math.min(...values) : sum;
}

/** Cents as a money figure with two decimals. */
export function money(c: number): string {
  const sign = c < 0 ? '-' : '';
  const a = Math.abs(c);
  return `${sign}${Math.floor(a / 100)}.${String(a % 100).padStart(2, '0')}`;
}
