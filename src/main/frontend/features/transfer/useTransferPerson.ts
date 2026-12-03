import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/**
 * Transfer the person to another sheet (by id): a steward only (403); this sheet's own id, or a
 * name, alias or contact already on the other sheet (409), or a retired person (422) is refused.
 * The person leaves this sheet with everything tied to them, so the whole sheet is re-read either way.
 */
export function useTransferPerson(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (toSheet: string) =>
      postJson<unknown>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${personId}/transfer`, { toSheet }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
