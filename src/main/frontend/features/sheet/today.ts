import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { liveKey, useLiveReads } from '../../api/liveReads';
import { useSession } from '../session/session';

/** `lastSettleBatch`: the number of the sheet's last bulk settle batch; null when there has been none. */
export type SheetView = { id: string; today: string; archived: boolean; lastSettleBatch: number | null };

export const sheetViewKey = (sheet: string) => ['sheet', sheet, 'view'] as const;

/** The active sheet as the store holds it, including its "today" (YYYY-MM-DD). */
export function useSheetView(sheet: string) {
  const live = useLiveReads();
  const session = useSession();
  return useQuery({
    queryKey: liveKey(sheetViewKey(sheet), live),
    queryFn: () => getJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}`, live),
    enabled: sheet !== '' && !!session.data?.user,
  });
}

/**
 * The sheet's today. Every date-dependent decision and every default date on the screen uses this,
 * never the browser's clock. Undefined until the sheet has been read.
 */
export function useSheetToday(sheet: string): string | undefined {
  return useSheetView(sheet).data?.today;
}
