import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { postJson } from '../../api/http';
import { asString, useSearchParam } from '../../url/useSearchParam';

// Who is signed in and which sheet is open both live in the URL (`user`, `sheet`), so every
// feature reads them directly with these hooks.
export const useCurrentUser = () => useSearchParam('user', asString);
export const useSheetParam = () => useSearchParam('sheet', asString);

/** A loaded sheet. `today` (YYYY-MM-DD) is the sheet's date: every date decision and default
 *  date in the app uses it, never the real clock. */
export type SheetView = { id: string; today: string };

/** The loaded sheet: loading an id never used before starts an empty sheet on the server. */
export function useSheet({ refetchOnMount = true }: { refetchOnMount?: boolean } = {}) {
  const [user] = useCurrentUser();
  const [sheet] = useSheetParam();
  return useQuery({
    queryKey: ['sheet', sheet],
    queryFn: () => postJson<SheetView>(`/api/sheets/${encodeURIComponent(sheet)}/load`, { user }),
    enabled: user !== '' && sheet !== '',
    refetchOnMount,
  });
}

/** The sheet's today (YYYY-MM-DD), or '' until the sheet is loaded. Use this — never `new Date()`
 *  — for any date decision or default date. */
export function useSheetToday(): string {
  // Reading the today must not re-load the sheet (the picker owns loading it).
  const loaded = useSheet({ refetchOnMount: false });
  return loaded.data?.today ?? '';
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
        predicate: (q) => q.queryKey[0] !== 'sheet' && q.queryKey.includes(view.id),
      });
    },
  });
}
