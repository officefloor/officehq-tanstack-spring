import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/**
 * A person's statements as the server reports them: how many were taken, and the last one's
 * due-total (two decimals; null when it was n/a) and date (yyyy-mm-dd), and one line per statement
 * still standing, oldest first (by date; a merge or transfer's statements fall among them by date).
 * Only people with one.
 */
export type StatementLine = { date: string; dueTotal: string | null };
export type StatementSummary = {
  personId: number;
  count: number;
  dueTotal: string | null;
  date: string;
  lines: StatementLine[];
};

const sheetPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;
const statementsKey = (sheetId: string) => ['sheet', sheetId, 'statements'];

/** Every person's statement summary, under ['sheet', id, 'statements']. */
export function useStatements(sheetId: string) {
  return useQuery({
    queryKey: statementsKey(sheetId),
    queryFn: () => getJson<StatementSummary[]>(`${sheetPath(sheetId)}/statements`),
  });
}

/**
 * Take a statement of the person: it binds their counting claims to their figures now (or as they
 * stood at the end of `asOf`, a yyyy-mm-dd on or before the sheet's today; blank: now), so the
 * claims are re-read with the statements.
 */
export function useTakeStatement(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: (asOf: string) =>
      postJson<StatementSummary>(`${sheetPath(sheetId)}/people/${personId}/statement`, { asOf }),
    onSettled: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: ['sheet', sheetId, 'claims'] }),
      ]);
    },
  });
}

/**
 * Cancel the person's last statement (a steward only): the claims it bound are live again, so the
 * claims are re-read with the statements.
 */
export function useCancelStatement(sheetId: string, personId: number) {
  return useMutation({
    mutationFn: () => postJson<StatementSummary>(`${sheetPath(sheetId)}/people/${personId}/statement/cancel`, {}),
    onSettled: async () => {
      await Promise.all([
        queryClient.invalidateQueries({ queryKey: statementsKey(sheetId) }),
        queryClient.invalidateQueries({ queryKey: ['sheet', sheetId, 'claims'] }),
      ]);
    },
  });
}
