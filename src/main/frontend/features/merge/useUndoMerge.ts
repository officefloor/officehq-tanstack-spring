import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/**
 * Undo the last merge into the person: only whoever made it, a steward (403), on the sheet-today it
 * was made, while there is one to undo (409). The merged person comes back with their claims, so
 * the whole sheet is re-read either way.
 */
export function useUndoMerge(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: () =>
      postJson<unknown>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${personId}/merge-undo`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
