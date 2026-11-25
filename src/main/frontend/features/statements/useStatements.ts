import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/**
 * A person's statements: how many have been taken, and the last one's due-total (a two-decimal
 * string, null when it was n/a) and date (the sheet's today when it was taken). People with none
 * are not listed.
 */
export type StatementSummary = {
  personId: number;
  count: number;
  lastDueTotal: string | null;
  lastDate: string;
  /** Each statement still standing, oldest first (by date, then as taken): date and due-total (null: n/a). */
  lines: { date: string; dueTotal: string | null }[];
};

export const statementsKey = (sheetId: string) => ['sheet', sheetId, 'statements'] as const;

/** Each person's statements on the sheet, summed up. */
export function useStatements(sheetId: string) {
  return useQuery({
    queryKey: statementsKey(sheetId),
    queryFn: () => getJson<StatementSummary[]>(`/api/sheets/${encodeURIComponent(sheetId)}/statements`),
  });
}
