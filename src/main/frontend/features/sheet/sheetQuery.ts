import { useQuery } from '@tanstack/react-query';
import { getJson, getJsonUnpreviewed, postJson, putJson } from '../../api/http';

/** A sheet as the store holds it. `today` (yyyy-MM-dd) is the sheet's own today: every date
 *  decision and default date on the sheet uses it, never the real clock. */
/** `archived`: every change to the sheet is refused, everything stays visible. `lastBatch`: the
 *  number of the sheet's last settle batch (a bulk settle that settled at least one claim), null while none. */
export type Sheet = { id: string; today: string; archived: boolean; lastBatch?: number | null };

export const sheetKey = (id: string) => ['sheet', id] as const;

/** The active sheet as the store holds it; disabled until a sheet id and a user are set. */
export function useSheet(id: string, user: string) {
  return useQuery({
    queryKey: sheetKey(id),
    queryFn: () => getJson<Sheet>(`/api/sheets/${encodeURIComponent(id)}`, user),
    enabled: id !== '' && user !== '',
  });
}

/** The sheet's own today, whatever preview date this screen shows (the as-of date under one). */
export function useSheetRealToday(id: string, user: string, preview: string) {
  return useQuery({
    queryKey: [...sheetKey(id), 'real-today', preview],
    queryFn: () => getJsonUnpreviewed<Sheet>(`/api/sheets/${encodeURIComponent(id)}`, user).then((s) => s.today),
    enabled: id !== '' && user !== '' && preview !== '',
  });
}

/** Change the sheet's today; resolves to the sheet as the store now holds it. */
export function putToday(id: string, today: string, user: string) {
  return putJson<Sheet>(`/api/sheets/${encodeURIComponent(id)}/today`, { today }, user);
}

/** The sheet's today (yyyy-MM-dd), '' until the sheet is loaded. Use this for every date default. */
export function useSheetToday(id: string, user: string): string {
  return useSheet(id, user).data?.today ?? '';
}

/** Archive the sheet (a steward only); resolves to the sheet as the store now holds it. */
export function postArchive(id: string, user: string) {
  return postJson<Sheet>(`/api/sheets/${encodeURIComponent(id)}/archive`, {}, user);
}

/** Clone the sheet to another, never-used id (a steward only); resolves to the id the clone was made as. */
export function postClone(id: string, to: string, user: string) {
  return postJson<{ to: string }>(`/api/sheets/${encodeURIComponent(id)}/clone`, { to }, user);
}
