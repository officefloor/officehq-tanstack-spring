import { useCallback } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';

/** The people-list columns a user may switch off, in the order the chooser offers them. */
export const COLUMNS = [
  'claimed',
  'due-total',
  'excess',
  'statement-count',
  'stated-total',
  'statement-date',
  'overdue-count',
  'overdue-total',
  'patrons',
  'backing',
  'hold',
  'retired',
  'terms',
  'contact',
  'aliases',
] as const;
export type ColumnKey = (typeof COLUMNS)[number];

export const hiddenColumnsKey = (sheetId: string, user: string) => ['user', user, 'columns', sheetId] as const;

const columnsPath = (sheetId: string, user: string) =>
  `/api/users/${encodeURIComponent(user)}/sheets/${encodeURIComponent(sheetId)}/columns`;

/** The columns the user has switched off on their screen (none while it loads). A live read: never as of a date. */
export function useHiddenColumns(sheetId: string, user: string) {
  return useQuery({
    queryKey: hiddenColumnsKey(sheetId, user),
    queryFn: () => getJson<string[]>(columnsPath(sheetId, user), { live: true }),
    enabled: !!user && !!sheetId,
  });
}

/** Whether the user's screen shows the column (every column is shown until switched off). */
export function useColumnShown(sheetId: string, user: string): (column: ColumnKey) => boolean {
  const hidden = useHiddenColumns(sheetId, user).data;
  return useCallback((column: ColumnKey) => !(hidden ?? []).includes(column), [hidden]);
}

/**
 * Shows or switches off one column. The screen follows at once; the store is told one column at a
 * time, so presses in quick succession never undo each other.
 */
export function useChooseColumn(sheetId: string, user: string) {
  const qc = useQueryClient();
  const key = hiddenColumnsKey(sheetId, user);
  const mutationKey = ['choose-column', sheetId, user];
  return useMutation({
    mutationKey,
    mutationFn: (body: { column: ColumnKey; shown: boolean }) => postJson<void>(columnsPath(sheetId, user), body),
    onMutate: async ({ column, shown }) => {
      await qc.cancelQueries({ queryKey: key });
      qc.setQueryData<string[]>(key, (old) => {
        const rest = (old ?? []).filter((c) => c !== column);
        return shown ? rest : [...rest, column];
      });
    },
    onSettled: () => {
      // Re-read only once the last press is stored, so a read never undoes a press still on its way.
      if (qc.isMutating({ mutationKey }) <= 1) return qc.invalidateQueries({ queryKey: key });
    },
  });
}
