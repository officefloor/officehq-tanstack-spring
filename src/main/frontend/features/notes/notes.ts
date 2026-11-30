import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A note on the sheet: the sheet's today when it was added (YYYY-MM-DD), who added it, its text. */
export type Note = { id: number; addedOn: string; user: string; text: string };

const notesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/notes`;

/** The sheet's notes, newest first (as of the screen's as-of date, those added by then). */
export function useNotes(sheet: string) {
  return useQuery({
    queryKey: ['notes', sheet],
    queryFn: () => getJson<Note[]>(notesPath(sheet)),
  });
}

/** Add a note (trimmed) to the sheet; a blank one is refused. */
export function useAddNote(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (text: string) => postJson<Note>(notesPath(sheet), { user, text }),
    onSuccess: () => client.invalidateQueries({ queryKey: ['notes', sheet] }),
  });
}
