import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';
import type { Claim } from '../claims/useClaims';

export type QuickAddInput = { name: string; amount: string };

/**
 * Quick-add: a DRAFT claim of the amount, dated the sheet's today, for the person of that name —
 * added first with the sheet's default grade (A unless set) when not on the sheet. One change on the server: a refusal (400 for a
 * blank name or a bad amount, 409 for a claim in a closed period) adds neither. The whole sheet is
 * re-read after, as it may have a new person as well as a new claim.
 */
export function useQuickAdd(sheetId: string) {
  return useMutation({
    mutationFn: (input: QuickAddInput) =>
      postJson<Claim>(`/api/sheets/${encodeURIComponent(sheetId)}/quick-add`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
