import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/**
 * Undo the transfer that brought the person to this sheet: a steward only (403), on the
 * sheet-today they arrived, for a person who arrived by transfer (409). They go back to the sheet
 * they came from, so the whole sheet is re-read either way.
 */
export function useUndoTransfer(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: () =>
      postJson<unknown>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${personId}/transfer-undo`, {}),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
