import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** One of the sheet's notes: its text, who added it and the sheet's today when it was added. */
export type NoteView = { id: number; text: string; by: string; on: string };

export const notesKey = (sheetId: string) => ['sheet', sheetId, 'notes'] as const;

// The sheet's notes, newest first. Keyed under the sheet, so re-loading the sheet re-reads them.
export const notesQuery = (sheetId: string) =>
  queryOptions({
    queryKey: notesKey(sheetId),
    queryFn: () => getJson<NoteView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/notes`),
  });

export function useNotes(sheetId: string) {
  return useQuery(notesQuery(sheetId));
}
