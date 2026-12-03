import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

export type ImportPeopleResult = { added: number };

/**
 * Import people: lines of name,grade,terms,contact add a person each, in order, as the person
 * form would. All or none: any line the form would refuse, or a name or contact repeated within
 * the import, refuses the whole import and adds nothing.
 */
export function useImportPeople(sheetId: string) {
  return useMutation({
    mutationFn: (text: string) =>
      postJson<ImportPeopleResult>(`/api/sheets/${encodeURIComponent(sheetId)}/people/import`, { text }),
    onSuccess: () => {
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}
