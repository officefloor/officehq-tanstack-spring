import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

export type SheetView = { id: string; today: string; archived: boolean };

/** Query key for the sheet itself (its today); under sheetKey, so a re-load re-reads it. */
export const sheetTodayKey = (sheet: string) => [...sheetKey(sheet), 'today'] as const;

/**
 * The sheet's today (YYYY-MM-DD). Every date-dependent decision and default date on the screen
 * uses this, never the browser's clock.
 */
export function useSheetToday(sheet: string): string | undefined {
  return useSheetView(sheet)?.today;
}

/** The sheet as the store holds it (its today, whether it is archived). */
export function useSheetView(sheet: string): SheetView | undefined {
  const q = useQuery({
    queryKey: sheetTodayKey(sheet),
    queryFn: () => getJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}`),
  });
  return q.data;
}
