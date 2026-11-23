import { useQuery } from '@tanstack/react-query';
import { PREVIEW, getJson } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';

/** `lastSettleBatch` is the number of the sheet's last bulk-settle batch (0 before any). */
export type SheetView = { id: string; today: string; archived: boolean; lastSettleBatch: number };

/** The query key for the sheet itself; loading the sheet resets everything under ['sheet', id]. */
export const sheetKey = (sheetId: string) => ['sheet', sheetId, 'sheet'] as const;

/**
 * The sheet as the store holds it, including its "today" (yyyy-mm-dd). Every date decision and
 * default date on the screen uses the sheet's today, never the real clock.
 */
export function useSheet(sheetId: string, user: string) {
  return useQuery({
    queryKey: sheetKey(sheetId),
    queryFn: () =>
      getJson<SheetView>(
        `/api/sheets/${encodeURIComponent(sheetId)}?user=${encodeURIComponent(user)}`,
      ),
  });
}

/** The sheet's today (yyyy-mm-dd) as this screen's figures take it, or '' while it loads: the
 *  screen's preview date while one is set (features/preview), else the sheet's real today. */
export function useSheetToday(sheetId: string, user: string): string {
  const [preview] = useSearchParam(PREVIEW, asString);
  const today = useSheet(sheetId, user).data?.today ?? '';
  return today !== '' && preview !== '' ? preview : today;
}
