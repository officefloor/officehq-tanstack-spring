import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** A person's statements: how many, the last one's due-total ("n/a" where unknown) and its date. */
export type StatementSummary = { count: number; dueTotal: string; date: string };

/** Query key for the sheet's statements; under sheetKey, so a re-load re-reads it. */
export const statementsKey = (sheet: string) => [...sheetKey(sheet), 'statements'] as const;

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;
export const statementPath = (sheet: string, personId: number) =>
  `${sheetPath(sheet)}/people/${personId}/statement`;
export const statementCancelPath = (sheet: string, personId: number) =>
  `${statementPath(sheet, personId)}/cancel`;

/** Each person's statement summary by person id; a person with none is left out. */
export function useStatements(sheet: string) {
  return useQuery({
    queryKey: statementsKey(sheet),
    queryFn: () => getJson<Record<string, StatementSummary>>(`${sheetPath(sheet)}/statements`),
  });
}
