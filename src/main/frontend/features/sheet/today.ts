import { useQuery } from '@tanstack/react-query';
import { getJson, getJsonNow } from '../../api/http';
import { sheetKey } from '../session/session';

export type SheetView = { id: string; today: string; archived: boolean;
  /** The parent sheet's id: a grade with no rate in force on a date uses the parent's; '' when none. */
  parent: string };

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

/** Query key for the sheet as the store holds it now, whatever as-of date the screen shows. */
export const sheetNowKey = (sheet: string) => [...sheetKey(sheet), 'now'] as const;

/** The sheet's parent sheet id as the store holds it now ('' when none), not as of a date. */
export function useSheetParent(sheet: string): string | undefined {
  const q = useQuery({
    queryKey: sheetNowKey(sheet),
    queryFn: () => getJsonNow<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}`),
  });
  return q.data?.parent;
}
