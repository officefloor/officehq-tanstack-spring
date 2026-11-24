import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** One of the sheet's notes: the sheet's today when it was added, who added it, and its text. */
export type Note = { id: number; on: string; by: string; text: string };

/** Under the sheet's key, so loading the sheet re-reads its notes. */
export const notesKey = (sheetId: string) => [...sheetKey(sheetId), 'notes'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/notes`;

/** Adds a note; the server trims it and refuses a blank one. */
export function addNote(sheetId: string, text: string, user: string): Promise<Note> {
  return postJson<Note>(base(sheetId), { text }, asUser(user));
}

/** The sheet's notes, newest first (under an as-of date, those added by then). */
export function useNotes(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: notesKey(sheetId),
    queryFn: () => getJson<Note[]>(base(sheetId), asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}
