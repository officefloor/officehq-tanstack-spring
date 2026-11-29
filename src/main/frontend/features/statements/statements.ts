import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A statement taken for a person: its date (the date it was taken as of, else the sheet's today when taken), their
 *  due-total then (two decimals; null: n/a), how many of their claims counted, and the sheet's today when it was taken. */
export type Statement = { id: number; personId: number; date: string; dueTotal: string | null; claims: number; takenOn: string };

/** Under ['sheet', id], so loading the sheet re-reads it from the store. */
export const statementsKey = (sheet: string) => ['sheet', sheet, 'statements'] as const;

/** The sheet's statements, oldest first. */
export function useStatements(sheet: string) {
  return useQuery({
    queryKey: statementsKey(sheet),
    queryFn: () => getJson<Statement[]>(`/api/sheets/${encodeURIComponent(sheet)}/statements`),
  });
}
