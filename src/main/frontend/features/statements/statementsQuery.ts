import { useQuery } from '@tanstack/react-query';
import { deleteJson, getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A person's statements: how many were taken, and the last one's due-total (two decimals, or
 *  n/a) and date (yyyy-MM-dd, the sheet's today when it was taken). A person with none is absent. */
export type StatementSummary = {
  personId: number;
  count: number;
  dueTotal: string;
  date: string;
  /** Each statement still standing, oldest first by date: its date and due-total. */
  lines: { date: string; dueTotal: string }[];
};

// Kept under the sheet's key, so (re-)loading a sheet drops it and re-reads it from the store.
export const statementsKey = (sheetId: string) => [...sheetKey(sheetId), 'statements'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

export function useStatements(sheetId: string, user: string) {
  return useQuery({
    queryKey: statementsKey(sheetId),
    queryFn: () => getJson<StatementSummary[]>(`${base(sheetId)}/statements`, user),
    enabled: sheetId !== '' && user !== '',
  });
}

/** Take a statement for the person: binds their counting claims to the figures they have now, or
 *  as they stood at the end of `asOf` (yyyy-MM-dd, on or before the sheet's today; blank: now). */
export function takeStatement(sheetId: string, personId: number, user: string, asOf = '') {
  return postJson<void>(`${base(sheetId)}/people/${personId}/statements`, asOf ? { asOf } : {}, user);
}

/** Cancel the person's last statement (a steward): the claims it bound are live again. */
export function cancelStatement(sheetId: string, personId: number, user: string) {
  return deleteJson<void>(`${base(sheetId)}/people/${personId}/statements/last`, user);
}
