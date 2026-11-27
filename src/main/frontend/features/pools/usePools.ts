import { useQueries, useQuery } from '@tanstack/react-query';
import { getJson, getJsonAsOf } from '../../api/http';

/** A member of a pool: a person of the sheet (personId) or another pool (memberPool, its name), with a share
 *  percent (two decimals), and its cut of the pool's pot (two decimals; null when the pool is not balanced or has
 *  no pot). A pool's pot is the sheet's pot, or, for a pool that is a member of another, its cut there. */
export type PoolMemberView = {
  id: number;
  personId: number | null;
  memberPool: string | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string | null;
  /** The membership's dates (inclusive, ISO; null: open-ended). A member whose dates do not include the
   *  sheet's today is left out: not in the total share, not in the balance, no cut (null). */
  from: string | null;
  to: string | null;
};

/** One of the sheet's pools: a trimmed name (once per sheet, never a crew's), or a crew as a pool (its id
 *  negative: minus the crew's; the lead then the members at equal shares, the remainder on the lead); its
 *  members in the order they were added, the total share (a retired member's counting as given) and whether that total is exactly 100.00. */
export type PoolView = { id: number; name: string; members: PoolMemberView[]; totalShare: string; balanced: boolean };

export const poolsKey = (sheetId: string) => ['sheet', sheetId, 'pools'] as const;

// The sheet's pools, by name. Keyed under the sheet, so re-loading the sheet re-reads them.
export function usePools(sheetId: string) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<PoolView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`),
  });
}

/**
 * The sheet's pools as they stood at the end of each period whose to-date is on or before the sheet's today
 * (the pool, its members, the pot and the holds as they were then, that day the sheet's today), by period name.
 * Keyed under the sheet, so re-loading the sheet re-reads them.
 */
export function usePoolHistory(sheetId: string, periods: { name: string; to: string }[], today: string) {
  const past = today === '' ? [] : periods.filter((p) => p.to <= today);
  return useQueries({
    queries: past.map((p) => ({
      queryKey: [...poolsKey(sheetId), 'asOf', p.to] as const,
      queryFn: () => getJsonAsOf<PoolView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`, p.to),
    })),
    combine: (results) => {
      const byPeriod = new Map<string, PoolView[]>();
      past.forEach((p, i) => {
        const data = results[i]?.data;
        if (data) byPeriod.set(p.name, data);
      });
      return byPeriod;
    },
  });
}

/** A member's cut in a pool as it stood then (matched by pool id and the person or member pool), or '' when none. */
export function cutThen(then: PoolView[] | undefined, pool: PoolView, m: PoolMemberView): string {
  const p = then?.find((x) => x.id === pool.id);
  const was = p?.members.find((x) =>
    m.memberPool !== null ? x.memberPool === m.memberPool : x.memberPool === null && x.personId === m.personId,
  );
  return was?.cut ?? '';
}

/** A member's key in a closed period's fixed pool cuts: `<poolId>:<personId>` or `<poolId>:pool:<name>`. */
export function frozenCutKey(pool: PoolView, m: PoolMemberView): string {
  return `${pool.id}:${m.memberPool !== null ? `pool:${m.memberPool}` : m.personId}`;
}

/**
 * A member's cut for a period: for a closed (or soft-closed) period the one fixed when it was closed ('' when
 * it had none then), else as it stood at the end of the period (see usePoolHistory; '' before its end).
 */
export function periodCut(
  period: { poolCuts: Record<string, string> | null; closed: boolean; soft: boolean },
  then: PoolView[] | undefined,
  pool: PoolView,
  m: PoolMemberView,
): string {
  if ((period.closed || period.soft) && period.poolCuts) return period.poolCuts[frozenCutKey(pool, m)] ?? '';
  return cutThen(then, pool, m);
}
