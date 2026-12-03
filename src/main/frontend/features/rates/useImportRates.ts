import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

export type RateImportResult = { set: number };

/**
 * Import rates: lines of grade,rate,from,to (from and to may be absent or blank) set a rate each,
 * in order, exactly as the rate form would. All or none: any line the rate form would refuse, or
 * no lines at all, refuses the whole import (400) and sets nothing.
 */
export function useImportRates(sheetId: string) {
  return useMutation({
    mutationFn: (text: string) =>
      postJson<RateImportResult>(`/api/sheets/${encodeURIComponent(sheetId)}/rates/import`, { text }),
    // the sheet is re-read without being awaited, so the count shows before the new figures do
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
