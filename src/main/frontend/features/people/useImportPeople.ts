import { useMutation } from '@tanstack/react-query';
import { postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

export type ImportPeopleResult = { added: number; updated: number };

/**
 * Import people: lines of name,grade,terms,contact, in order. A line naming a person on the sheet
 * (by name or alias) updates them as the person form's edit would; any other adds a person. All or
 * none: any line the form would refuse, or a name or contact repeated within the import, refuses
 * the whole import and changes nothing.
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
