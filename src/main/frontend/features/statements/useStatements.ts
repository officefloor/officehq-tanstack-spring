import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A statement taken for a person: their due-total then (two decimals or 'n/a'), and the sheet's today then. */
export type StatementView = { id: number; personId: number; date: string; dueTotal: string; claims: number };

export const statementsKey = (sheetId: string) => ['sheet', sheetId, 'statements'] as const;

// The sheet's statements, oldest first. Keyed under the sheet, so re-loading the sheet re-reads them.
export function useStatements(sheetId: string) {
  return useQuery({
    queryKey: statementsKey(sheetId),
    queryFn: () => getJson<StatementView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/statements`),
  });
}
