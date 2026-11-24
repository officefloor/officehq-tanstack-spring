import { useQuery } from '@tanstack/react-query';
import { asUser, postJson } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { useCurrentUser } from '../session/session';

/** A sheet as the store holds it. `today` (YYYY-MM-DD) is the sheet's own today: every date
 *  decision and every default date on the sheet uses it, never the real clock. */
export type Sheet = { id: string; today: string; archived: boolean;
  /** The number of the sheet's last bulk settle batch; null when there has been none. */
  lastSettleBatch?: number | null;
  /** The parent sheet's id; null when none. */
  parent?: string | null };

/** The active sheet id ('' when none is loaded). It lives in the URL, as `sheet`. */
export function useSheetId(): [string, (id: string | undefined) => void] {
  return useSearchParam('sheet', asString);
}

/** Every query for a sheet's data is keyed under this, so loading the sheet re-reads all of it. */
export const sheetKey = (id: string) => ['sheet', id] as const;

export function loadSheet(id: string, user: string): Promise<Sheet> {
  return postJson<Sheet>(`/api/sheets/${encodeURIComponent(id)}/load`, {}, asUser(user));
}

export function saveToday(id: string, today: string, user: string): Promise<Sheet> {
  return postJson<Sheet>(`/api/sheets/${encodeURIComponent(id)}/today`, { today }, asUser(user));
}

export function cloneSheet(id: string, to: string, user: string): Promise<{ to: string }> {
  return postJson<{ to: string }>(`/api/sheets/${encodeURIComponent(id)}/clone`, { to }, asUser(user));
}

export function archiveSheet(id: string, user: string): Promise<Sheet> {
  return postJson<Sheet>(`/api/sheets/${encodeURIComponent(id)}/archive`, {}, asUser(user));
}

/** The active sheet's today ('' when no sheet is loaded). Use this for every default date. */
export function useSheetToday(): string {
  return useSheet().data?.today ?? '';
}

/** The active sheet as the store holds it. */
export function useSheet() {
  const [user] = useCurrentUser();
  const [id] = useSheetId();
  return useQuery({
    queryKey: sheetKey(id),
    queryFn: () => loadSheet(id, user),
    enabled: id !== '' && user !== '',
  });
}
