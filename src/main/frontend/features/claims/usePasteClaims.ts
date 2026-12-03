import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

export type PasteResult = { added: number };

/**
 * Paste claims: lines of name,amount,date,note make a claim each, in order, for the named
 * person on the sheet (or update a matching DRAFT), and open it as the open button would. All or none: any line the claim form would refuse, or an unknown name,
 * refuses the whole paste (400) and adds nothing.
 */
export function usePasteClaims(sheetId: string) {
  return useMutation({
    mutationFn: (text: string) =>
      postJson<PasteResult>(`/api/sheets/${encodeURIComponent(sheetId)}/paste-claims`, { text }),
    // the sheet is re-read without being awaited, so the count shows before the new rows do
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
