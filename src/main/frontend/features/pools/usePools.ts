import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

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
