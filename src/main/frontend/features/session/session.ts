import { useIsFetching, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { postJson } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';

// Who is signed in and which sheet is open both live in the URL (`user`, `sheet`), so every
// feature reads them directly with these hooks.
export const useCurrentUser = () => useSearchParam('user', asString);
export const useSheetParam = () => useSearchParam('sheet', asString);

/** A loaded sheet. `today` (YYYY-MM-DD) is the sheet's date: every date decision and default
 *  date in the app uses it, never the real clock. */
export type SheetView = { id: string; today: string; archived: boolean;
  /** The number of the sheet's last bulk-settle batch; null when there has been none. */
  lastBatch?: number | null };

/** The loaded sheet: loading an id never used before starts an empty sheet on the server. */
export function useSheet({ refetchOnMount = true }: { refetchOnMount?: boolean } = {}) {
  const [user] = useCurrentUser();
  const [sheet] = useSheetParam();
  const client = useQueryClient();
  return useQuery({
    queryKey: ['sheet', sheet],
    queryFn: async () => {
      const view = await postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/load`, { user });
      // (re-)loading a sheet re-reads everything kept under it: drop what was read before
      client.removeQueries({ predicate: (q) => sheetData(q.queryKey, view.id) });
      return view;
    },
    enabled: user !== '' && sheet !== '',
    refetchOnMount,
  });
}

/** The today the screen's figures are worked out on (YYYY-MM-DD), or '' until the sheet is loaded:
 *  the sheet's today, or the screen's preview date while one is set (not under an as-of view, whose
 *  date is the loaded today). Use this — never `new Date()` — for any date decision on screen. */
export function useSheetToday(): string {
  // Reading the today must not re-load the sheet (the picker owns loading it).
  const loaded = useSheet({ refetchOnMount: false });
  const [preview] = useSearchParam('preview', asString);
  const [asOf] = useSearchParam('asof', asString);
  const today = loaded.data?.today ?? '';
  return today !== '' && preview !== '' && asOf === '' ? preview : today;
}

/** Change the open sheet's today; once saved, everything on the sheet is re-read. */
export function useSetSheetToday() {
  const [user] = useCurrentUser();
  const [sheet] = useSheetParam();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (today: string) =>
      postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/today`, { user, today }),
    onSuccess: async (view) => {
      client.setQueryData(['sheet', view.id], view);
      // Everything else kept under this sheet may depend on its today: re-read it.
      await client.invalidateQueries({
        predicate: (q) => sheetData(q.queryKey, view.id),
      });
    },
  });
}

/** Archive the open sheet (a steward only): from then on every change to it is refused. */
export function useArchiveSheet() {
  const [user] = useCurrentUser();
  const [sheet] = useSheetParam();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/archive`, { user }),
    onSuccess: (view) => {
      client.setQueryData(['sheet', view.id], view);
    },
  });
}

/** Clone the open sheet to another, never used, id (a steward only); answers with the clone's id. */
export function useCloneSheet() {
  const [user] = useCurrentUser();
  const [sheet] = useSheetParam();
  return useSubmitMutation({
    mutationFn: (to: string) =>
      postJson<{ to: string }>(`/api/sheets/${encodeURIComponent(sheet)}/clone`, { user, to }),
  });
}

/** Whether a query key is data kept under the sheet (anything but the sheet itself). */
export function sheetData(key: readonly unknown[], sheet: string): boolean {
  return key[0] !== 'sheet' && key.includes(sheet);
}

/** Whether everything the open sheet's screens read has arrived: at least one of its queries
 *  exists, none is still waiting for its first answer and none is fetching. */
export function useSheetDataReady(sheet: string): boolean {
  const client = useQueryClient();
  const fetching = useIsFetching({ predicate: (q) => sheetData(q.queryKey, sheet) });
  const queries = client.getQueryCache().findAll({ predicate: (q) => sheetData(q.queryKey, sheet) });
  return fetching === 0 && queries.length > 0 && queries.every((q) => q.state.data !== undefined || q.state.status === 'error');
}
