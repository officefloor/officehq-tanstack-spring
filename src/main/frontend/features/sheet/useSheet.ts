import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type SheetView = { id: string; today: string; archived: boolean; lastSettleBatch: number | null; realToday?: string };

// The active sheet as the store holds it. Every feature that needs the sheet's today (a date
// decision, a default date) reads it from here — never from the real clock.
export function useSheet(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId],
    queryFn: () => getJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}`),
  });
}

/** The sheet's today (YYYY-MM-DD), or '' while it loads. */
export function useSheetToday(sheetId: string): string {
  return useSheet(sheetId).data?.today ?? '';
}

/** The sheet's real today (YYYY-MM-DD), whatever date this screen previews; '' while it loads. Changes use it. */
export function useSheetRealToday(sheetId: string): string {
  const data = useSheet(sheetId).data;
  return data?.realToday ?? data?.today ?? '';
}
