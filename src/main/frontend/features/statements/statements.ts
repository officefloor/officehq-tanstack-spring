import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson } from '../../api/http';
import { useCurrentUser } from '../session/session';

/** A person's statements: how many were taken, and the last one's due-total (two decimals; null
 *  when it was n/a) and date (the sheet's today when it was taken). */
export type StatementSummary = { personId: number; count: number; lastDueTotal: string | null; lastDate: string };

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;

/** Each person's statement summary; a person with no statement is not listed. */
export function useStatements(sheet: string) {
  return useQuery({
    queryKey: ['statements', sheet],
    queryFn: () => getJson<StatementSummary[]>(`${sheetPath(sheet)}/statements`),
  });
}

/** Take a statement for the person: it binds their counting claims, so the claims are re-read too. */
export function useTakeStatement(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<unknown>(`${sheetPath(sheet)}/people/${personId}/statements`, { user }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['statements', sheet] }),
        client.invalidateQueries({ queryKey: ['claims', sheet] }),
      ]),
  });
}

/** Cancel the person's last statement (a steward only): the claims it bound are live again, so the
 *  claims are re-read too. */
export function useCancelStatement(sheet: string, personId: number) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: () => postJson<unknown>(`${sheetPath(sheet)}/people/${personId}/statements/cancel`, { user }),
    onSuccess: () =>
      Promise.all([
        client.invalidateQueries({ queryKey: ['statements', sheet] }),
        client.invalidateQueries({ queryKey: ['claims', sheet] }),
      ]),
  });
}
