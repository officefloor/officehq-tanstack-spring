import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

export type OpeningImportResult = { done: number };

/**
 * Paste opening balances: lines of name,period,amount (a person by name or alias, a period on the
 * sheet, an amount of two decimals, 0.00 or more), each adding its amount to the person's carried
 * figure for that period. All or none: any bad line, or no lines at all, refuses the paste (400).
 */
export function useImportOpenings(sheetId: string) {
  return useMutation({
    mutationFn: (text: string) =>
      postJson<OpeningImportResult>(`/api/sheets/${encodeURIComponent(sheetId)}/openings/import`, { text }),
    // the periods are re-read without being awaited, so the count shows before the new figures do
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId, 'periods'] });
    },
  });
}
