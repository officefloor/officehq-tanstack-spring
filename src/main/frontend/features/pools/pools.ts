import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';

// The sheet's pools, in the order they were added. Each has members (a person and a share percent);
// its total share counts a retired member as 0.00, and it is balanced when the total is 100.00.
// With a pot set, each member of a balanced pool has a cut of it (null otherwise).

export type PoolMemberRow = { personId: number; name: string; share: string; retired: boolean; cut: string | null };
export type PoolRow = { id: number; name: string; members: PoolMemberRow[]; totalShare: string; balanced: boolean };

export const poolsKey = (sheet: string) => ['sheet', sheet, 'pools'] as const;

export function usePools() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: poolsKey(sheet),
    queryFn: () => getJson<PoolRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/pools`),
    enabled: sheet !== '',
  });
}
