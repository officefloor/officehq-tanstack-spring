import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, getRealJson, postJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';
import { asString, useSearchParam } from '../../url/useSearchParam';
import { myRoleQuery } from '../access/useAccess';
import { claimsQuery } from '../claims/useClaims';
import { notesQuery } from '../notes/useNotes';
import { peopleQuery } from '../people/usePeople';
import { ratesQuery } from '../rates/useRates';

/**
 * A sheet as the server reports it; `today` (yyyy-MM-dd) is the sheet's own date. An archived
 * sheet stays visible and refuses every change. `lastSettleBatch` is the number of its last bulk
 * settle batch, null when there has been none.
 */
export type Sheet = { id: string; today: string; archived: boolean; lastSettleBatch: number | null };

/** The active sheet id, kept in the URL (`?sheet=`); '' when none is loaded. */
export function useActiveSheet(): [string, (id: string | undefined) => void] {
  return useSearchParam('sheet', asString);
}

/**
 * Load a sheet by id: the server makes it (empty) when it has never been loaded. Every query of
 * the sheet lives under ['sheet', id, ...], so loading it — again or for the first time — makes
 * the screen re-read it from the store. Its consolidated figures take in other sheets (its
 * descendants), so every sheet's cached queries are marked to be re-read too.
 */
export function useLoadSheet() {
  const [, setActive] = useActiveSheet();
  return useMutation({
    mutationFn: (id: string) => postJson<Sheet>('/api/sheets/load', { id }),
    onSuccess: async (sheet) => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheet.id] });
      await queryClient.invalidateQueries({ queryKey: ['sheet'], refetchType: 'none' });
      // its people, claims, notes, rates and the user's role (which decides whose rows show) are read before it becomes the active sheet, so the screen never
      // shows the sheet's id beside rows still to come
      await Promise.all([
        queryClient.fetchQuery(peopleQuery(sheet.id)),
        queryClient.fetchQuery(claimsQuery(sheet.id)),
        queryClient.fetchQuery(notesQuery(sheet.id)),
        queryClient.fetchQuery(myRoleQuery(sheet.id)),
        queryClient.fetchQuery(ratesQuery(sheet.id)),
      ]);
      setActive(sheet.id);
    },
  });
}

const sheetPath = (id: string) => `/api/sheets/${encodeURIComponent(id)}`;

/** The sheet itself (id and today), under ['sheet', id, 'info']. */
export function useSheetInfo(sheetId: string) {
  return useQuery({
    queryKey: ['sheet', sheetId, 'info'],
    queryFn: () => getJson<Sheet>(sheetPath(sheetId)),
  });
}

/**
 * The sheet's today — the date every date decision and default date on the sheet uses, never the
 * real clock. '' until it has been read.
 */
export function useSheetToday(sheetId: string): string {
  return useSheetInfo(sheetId).data?.today ?? '';
}

/**
 * The sheet's real today, whatever preview date the screen shows, under ['sheet', id, 'today'];
 * '' until it has been read.
 */
export function useSheetRealToday(sheetId: string): string {
  return (
    useQuery({
      queryKey: ['sheet', sheetId, 'today'],
      queryFn: () => getRealJson<Sheet>(sheetPath(sheetId)),
    }).data?.today ?? ''
  );
}

/**
 * Change the sheet's today. Everything on the sheet may depend on the date, so the whole sheet is
 * re-read once it takes.
 */
export function useSetToday(sheetId: string) {
  return useMutation({
    mutationFn: (today: string) => putJson<Sheet>(`${sheetPath(sheetId)}/today`, { today }),
    onSuccess: async (sheet) => {
      queryClient.setQueryData(['sheet', sheetId, 'info'], sheet);
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** Whether the sheet is archived; undefined until it has been read. */
export function useSheetArchived(sheetId: string): boolean | undefined {
  return useSheetInfo(sheetId).data?.archived;
}

/** Archive the sheet (a steward only); the sheet is re-read once it takes. */
export function useArchiveSheet(sheetId: string) {
  return useMutation({
    mutationFn: () => postJson<Sheet>(`${sheetPath(sheetId)}/archive`, {}),
    onSuccess: async (sheet) => {
      queryClient.setQueryData(['sheet', sheetId, 'info'], sheet);
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/**
 * Clone the sheet to another id, one never used (a steward only). The clone is a sheet of its
 * own; this one is unchanged. Answers with the id the clone was made as.
 */
export function useCloneSheet(sheetId: string) {
  return useMutation({
    mutationFn: (to: string) => postJson<{ to: string }>(`${sheetPath(sheetId)}/clone`, { to }),
  });
}
