import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

export type SheetView = { id: string; today: string };

/** Query key for the sheet itself (its today); under sheetKey, so a re-load re-reads it. */
export const sheetTodayKey = (sheet: string) => [...sheetKey(sheet), 'today'] as const;

/**
 * The sheet's today (YYYY-MM-DD). Every date-dependent decision and default date on the screen
 * uses this, never the browser's clock.
 */
export function useSheetToday(sheet: string): string | undefined {
  const q = useQuery({
    queryKey: sheetTodayKey(sheet),
    queryFn: () => getJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}`),
  });
  return q.data?.today;
}
