import { useQueries, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { hundredths } from '../rates/useRates';

/**
 * A pool's member: a person (`personId`), or another pool (`poolName`, `personId` null);
 * `share` is a two-decimal string ("50.00"). A retired member's share counts in the total as given, but they get no cut.
 * `cut` is their two-decimal cut of the pool's pot (the sheet's pot, or for a pool that is a member of
 * another, its cut there); null when the pool is unbalanced or has no pot, or the member is out of its dates.
 * `from`/`to` are the membership's optional dates (both days included); `inForce` is false when they do
 * not include the sheet's today, and the member is then left out of the pool entirely.
 */
export type PoolMember = {
  personId: number | null;
  poolName: string | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string | null;
  from: string | null;
  to: string | null;
  inForce: boolean;
};

/**
 * One of the sheet's pools; balanced when `totalShare` is exactly "100.00". A crew is also a pool
 * (`crew` true, listed after the pools): its lead and members at equal shares (100.00 split as
 * patrons' shares are, the remainder on the lead); its members are changed through the crew.
 */
export type Pool = { id: number; name: string; members: PoolMember[]; totalShare: string; balanced: boolean; crew: boolean };

export const poolsKey = (sheetId: string) => ['sheet', sheetId, 'pools'] as const;

/** The sheet's pools, in the order they were added. */
export function usePools(sheetId: string) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`),
  });
}

/**
 * The sheet's pools as they stood at the end of each of the days (yyyy-mm-dd): the pools, their
 * members, the pot and the holds as they were then, with that day as the sheet's today (read
 * through the server's as-of view). By day; a day not read yet is missing.
 */
export function usePoolsAt(sheetId: string, days: string[]): Record<string, Pool[]> {
  const results = useQueries({
    queries: days.map((day) => ({
      queryKey: [...poolsKey(sheetId), 'at', day] as const,
      queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`, { asOf: day }),
    })),
  });
  const out: Record<string, Pool[]> = {};
  days.forEach((day, i) => {
    const data = results[i]?.data;
    if (data) out[day] = data;
  });
  return out;
}

/**
 * A member's cut in the pool as it stood (see {@link usePoolsAt}): '' when the pool or the member
 * was not there then, or had no cut.
 */
export function cutThen(pools: Pool[] | undefined, pool: Pool, member: PoolMember): string {
  const then = pools?.find((p) => p.crew === pool.crew && p.id === pool.id);
  const was = then?.members.find((m) =>
    member.poolName === null ? m.poolName === null && m.personId === member.personId : m.poolName === member.poolName);
  return was?.cut ?? '';
}

/**
 * The key a member's cut is fixed under when a period is closed or soft-closed: its pool
 * (`pool-<id>` or `crew-<id>`), then the member (`p<person id>` or `pool-<pool name>`).
 */
export function memberKey(pool: Pool, member: PoolMember): string {
  return `${pool.crew ? 'crew' : 'pool'}-${pool.id}-${member.poolName === null ? `p${member.personId}` : `pool-${member.poolName}`}`;
}

/**
 * A person's cut total: their cuts across every pool they are a member of, added up. A pool that
 * shows no cut (unbalanced, or no pot) adds nothing.
 */
export function cutTotalOf(pools: Pool[], personId: number | null): bigint {
  let total = 0n;
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.poolName !== null || m.cut === null) continue;
      if (personId === null || m.personId === personId) total += hundredths(m.cut);
    }
  }
  return total;
}

/** Every person's cut total ({@link cutTotalOf}), before trimming. */
export function cutFiguresOf(pools: Pool[], people: { id: number }[]): bigint[] {
  return people.map((p) => cutTotalOf(pools, p.id));
}
