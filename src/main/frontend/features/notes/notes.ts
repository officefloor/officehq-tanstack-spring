import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One note on the sheet: the sheet's today when it was added, who added it, and its text. */
export type Note = { id: number; date: string; user: string; text: string };

/** The query key for the sheet's notes; loading the sheet resets everything under ['sheet', id]. */
export const notesKey = (sheetId: string) => ['sheet', sheetId, 'notes'] as const;

/** The sheet's notes, newest first (under an as-of date, those added on or before it). */
export const notesQuery = (sheetId: string) =>
  queryOptions({
    queryKey: notesKey(sheetId),
    queryFn: () => getJson<Note[]>(`/api/sheets/${encodeURIComponent(sheetId)}/notes`),
  });

export function useNotes(sheetId: string) {
  return useQuery(notesQuery(sheetId));
}
