import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { hundredths } from '../rates/rates';

/** A pool member: a person (personId) or another pool (pool, its name), its name, its share
 *  percent (two decimals), whether the person has a retirement date set (their share still counts
 *  toward the pool's total; a pool never is), and its cut of the pool's pot (two decimals), or
 *  null when the pool is not balanced or has no pot. A retired member, or a person with a hold in
 *  force on the sheet's today, has a cut of 0.00; their share is spread over the members with a
 *  cut in proportion to those members' shares. A pool whose every member is retired shows no
 *  cuts (null); one whose members are all held, or held and retired, shows 0.00 for each. A pool that is a member of none has the
 *  sheet's pot; one that is a member of another has its cut there. A member whose dates do not
 *  include the sheet's today is left out entirely: not in the total share, no cut (null). */
export type PoolMember = {
  personId: number | null;
  pool: string | null;
  name: string;
  share: string;
  retired: boolean;
  cut: string | null;
  /** The membership's from-date and to-date (yyyy-mm-dd, inclusive), or null when not given. */
  from: string | null;
  to: string | null;
  /** For every period whose to-date is on or before the sheet's today, in the periods' order: the
   *  member's cut as it stood at the end of that period (the pool, its members, the pot and the
   *  holds as they were then, that day as the sheet's today), or null when there was none. */
  periodCuts: PeriodCut[];
};

/** A member's cut at the end of a period (its name): two decimals, or null for none. */
export type PeriodCut = { period: string; cut: string | null };

/** The key a member is shown under in its row's data-testid: the person's id, or pool-<name>. */
export const memberKey = (m: PoolMember) => (m.pool !== null ? `pool-${m.pool}` : String(m.personId));

/** A pool: its name, its total share (two decimals), whether that total is exactly 100.00, its
 *  members in the order they were added, a number ordering pools by when they were added (crews
 *  after the pools), and whether it is a crew. A crew is a pool of its lead and members at equal
 *  shares (the remainder on the lead); its members are the crew's, so none are added here. */
export type Pool = { name: string; totalShare: string; balanced: boolean; members: PoolMember[]; added: number; crew: boolean };

/** The query key for the sheet's pools; loading the sheet resets everything under ['sheet', id]. */
export const poolsKey = (sheetId: string) => ['sheet', sheetId, 'pools'] as const;

/** The sheet's pools, by name. */
export function usePools(sheetId: string) {
  return useQuery({
    queryKey: poolsKey(sheetId),
    queryFn: () => getJson<Pool[]>(`/api/sheets/${encodeURIComponent(sheetId)}/pools`),
  });
}

/** A share percent as typed: digits with up to two decimals. */
export const SHARE = /^\d+(\.\d{1,2})?$/;

/** A date as typed: yyyy-mm-dd. */
export const DATE = /^\d{4}-\d{2}-\d{2}$/;

/** A person's cut total: their cuts across every pool they are a member of, added up, as each
 *  pool shows them (a pool that shows no cuts adds nothing), in hundredths. */
export function personCutTotal(personId: number, pools: readonly Pool[]): bigint {
  let total = 0n;
  for (const pool of pools) {
    for (const m of pool.members) {
      if (m.pool === null && m.personId === personId && m.cut !== null) total += hundredths(m.cut);
    }
  }
  return total;
}

