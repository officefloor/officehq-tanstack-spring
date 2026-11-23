import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type SheetView = { id: string; today: string; archived: boolean };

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

/** The sheet's today (yyyy-mm-dd), or '' while it loads. */
export function useSheetToday(sheetId: string, user: string): string {
  return useSheet(sheetId, user).data?.today ?? '';
}
