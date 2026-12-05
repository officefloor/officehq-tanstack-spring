import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A note on the sheet: its text (trimmed), who added it, and the sheet's today when it was added. */
export type SheetNote = { id: number; addedOn: string; addedBy: string; text: string };

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const notesKey = (sheetId: string) => [...sheetKey(sheetId), 'notes'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/notes`;

/** The sheet's notes, newest first (under an as-of date, those added on or before it). */
export function useNotes(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: notesKey(sheetId),
    queryFn: () => getJson<SheetNote[]>(base(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Add a note; the server refuses (422) a blank one, (403) a viewer's and (409) one on an archived sheet. */
export function addNote(sheetId: string, text: string, user: string) {
  return postJson<SheetNote>(base(sheetId), { text }, user);
}
