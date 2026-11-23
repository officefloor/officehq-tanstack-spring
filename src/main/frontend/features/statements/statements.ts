import { queryOptions, useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A person's statements: how many, and the last one's due-total (two decimals, null when it was
 *  n/a) and date (yyyy-mm-dd: the sheet's today when it was taken, or the date it was taken as of). The lines
 *  are each statement as '<date> <due-total>', oldest first. People with none are left out. */
export type StatementSummary = { personId: number; count: number; lastDueTotal: string | null; lastDate: string; lines: string[] };

/** The query key for the sheet's statements; loading the sheet resets everything under ['sheet', id]. */
export const statementsKey = (sheetId: string) => ['sheet', sheetId, 'statements'] as const;

/** The query for each person's statement count and last statement. */
export const statementsQuery = (sheetId: string) =>
  queryOptions({
    queryKey: statementsKey(sheetId),
    queryFn: () => getJson<StatementSummary[]>(`/api/sheets/${encodeURIComponent(sheetId)}/statements`),
  });

/** Each person's statement count and last statement. */
export function useStatements(sheetId: string) {
  return useQuery(statementsQuery(sheetId));
}
