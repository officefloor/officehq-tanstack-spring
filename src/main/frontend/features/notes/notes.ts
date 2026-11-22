import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** A sheet note: the sheet's today when it was added, who added it, and its text. */
export type Note = { id: number; addedOn: string; user: string; text: string };

/** Query key for the sheet's notes; under sheetKey, so a re-load re-reads it. */
export const notesKey = (sheet: string) => [...sheetKey(sheet), 'notes'] as const;

export const notesPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}/notes`;

/** The sheet's notes, newest first (as of a date: those added while the sheet's today was on or before it). */
export function useNotes(sheet: string) {
  return useQuery({
    queryKey: notesKey(sheet),
    queryFn: () => getJson<Note[]>(notesPath(sheet)),
  });
}
