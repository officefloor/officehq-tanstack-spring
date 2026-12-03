import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';
import type { Person } from '../people/usePeople';

/**
 * Merge the person into another on the sheet (by id): a steward only (403); the same person (409)
 * or either of them retired (422) is refused. Everything on the sheet may move, so the whole
 * sheet is re-read either way.
 */
export function useMergePerson(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (intoId: number) =>
      postJson<Person>(`/api/sheets/${encodeURIComponent(sheetId)}/people/${personId}/merge`, { intoId }),
    onSettled: async () => {
      await queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
