import { useLiveReads } from '../../api/liveReads';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * The sheet; `lastSettleBatch` is the number of its last settle batch (null: none yet); `parent`
 * its parent sheet's id (null: none).
 */
export type SheetView = { id: string; today: string; archived: boolean; lastSettleBatch: number | null; parent: string | null };

/** The loaded sheet itself, its today included. Every date-dependent feature reads today here. */
export function useSheet(sheetId: string) {
  const { live, suffix } = useLiveReads();
  return useQuery({
    queryKey: ['sheet', sheetId, ...suffix],
    queryFn: () => getJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}`, { live }),
  });
}

/** The sheet's today (yyyy-mm-dd), or undefined until it has been read. */
export function useSheetToday(sheetId: string): string | undefined {
  return useSheet(sheetId).data?.today;
}
