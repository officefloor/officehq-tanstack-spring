import { useQuery } from '@tanstack/react-query';
import { getJson, postJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A steward's delegation of the steward role to a user, from a date to a date (yyyy-MM-dd),
 *  inclusive, by the sheet's today; `by` is the steward who delegated. */
export type DelegationRow = { id: number; user: string; by: string; from: string; to: string };

// Kept under the sheet's key, so (re-)loading a sheet drops them and re-reads them from the store.
export const delegationsKey = (sheetId: string) => [...sheetKey(sheetId), 'delegations'] as const;

const path = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}/delegations`;

export function useDelegations(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: delegationsKey(sheetId),
    queryFn: () => getJson<DelegationRow[]>(path(sheetId), user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** Delegate the steward role; a blank from- or to-date is the sheet's today. Refused unless the
 *  signed-in user is a steward, or when the to-date is before the from-date. */
export function delegate(sheetId: string, v: { user: string; from: string; to: string }, user: string) {
  return postJson<DelegationRow>(path(sheetId), { user: v.user, from: v.from || null, to: v.to || null }, user);
}
