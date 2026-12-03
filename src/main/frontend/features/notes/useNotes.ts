import { queryOptions, useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A note on the sheet: the sheet's today when it was added, who added it, and its text. */
export type Note = { id: number; day: string; user: string; text: string };

const notesPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/notes`;
const notesKey = (sheetId: string) => ['sheet', sheetId, 'notes'];

/** The sheet's notes, newest first, under ['sheet', id, 'notes']. */
export const notesQuery = (sheetId: string) =>
  queryOptions({ queryKey: notesKey(sheetId), queryFn: () => getJson<Note[]>(notesPath(sheetId)) });

export function useNotes(sheetId: string) {
  return useQuery(notesQuery(sheetId));
}

/** Add a note; a blank one (400) is refused, as is any change a viewer or an archived sheet asks. */
export function useAddNote(sheetId: string) {
  return useMutation({
    mutationFn: (text: string) => postJson<Note>(notesPath(sheetId), { text }),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: notesKey(sheetId) });
    },
  });
}
