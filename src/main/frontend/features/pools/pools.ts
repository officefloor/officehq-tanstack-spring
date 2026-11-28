import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

// The sheet's pools, in the order they were added. Each has members (a person and a share percent);
// its total share counts every member's share as given (a retired member's included), and it is balanced
// when the total is 100.00. With a pot set, each member of a balanced pool has a cut of it (null otherwise);
// a retired person, or one on a hold in force on the sheet's today, cuts 0.00, their share spread over the
// members with a cut. A pool whose every member is retired has no cuts (null). A member may be
// another pool: its pot is its cut in the pool above; a pool that is a member of none has the sheet's pot.
// A membership may run from a from-date to a to-date (null: unbounded); a member whose dates leave out the
// sheet's today is left out entirely: not in the total share, nor the balance, and no cut (null).
// A crew is also a pool (crew true, its id the crew's), listed after the sheet's own pools: its lead and
// members at equal shares of 100.00 (the remainder on the lead), with the sheet's pot; its members follow
// the crew's, so none is added to it here.

// Each member also has their cut as it stood at the end of each period whose to-date is on or before the
// sheet's today (periodCuts, earliest first; cut null when there was none then).
// A closed or soft-closed period instead carries each cut fixed when it was closed (whatever its to-date),
// until it is reopened.

// A member is a person (personId) or another pool (poolId, personId null).
export type PoolMemberRow = { personId: number | null; poolId: number | null; name: string; share: string; retired: boolean; cut: string | null; from: string | null; to: string | null; periodCuts: { period: string; cut: string | null }[] };
export type PoolRow = { id: number; name: string; crew: boolean; members: PoolMemberRow[]; totalShare: string; balanced: boolean };

export const poolsKey = (sheet: string) => ['sheet', sheet, 'pools'] as const;

export function usePools() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: poolsKey(sheet),
    queryFn: () => getJson<PoolRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/pools`),
    enabled: sheet !== '',
  });
}
