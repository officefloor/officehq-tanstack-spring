import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

export type SheetView = { id: string; today: string; archived: boolean };

/** The loaded sheet itself, its today included. Every date-dependent feature reads today here. */
export function useSheet(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId],
    queryFn: () => getJson<SheetView>(`/api/sheets/${encodeURIComponent(sheetId)}`),
  });
}

/** The sheet's today (yyyy-mm-dd), or undefined until it has been read. */
export function useSheetToday(sheetId: string): string | undefined {
  return useSheet(sheetId).data?.today;
}
