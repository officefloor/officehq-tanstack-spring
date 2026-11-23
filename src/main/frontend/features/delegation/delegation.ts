import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** The steward role delegated by a steward to a user from a date to a date (yyyy-mm-dd), inclusive:
 *  while the sheet's today is inside the range the user acts as a steward. */
export type DelegationView = { id: number; user: string; steward: string; from: string; to: string };

/** The query key for the sheet's delegations; loading the sheet resets everything under ['sheet', id]. */
export const delegationsKey = (sheetId: string) => ['sheet', sheetId, 'delegations'] as const;

export function useDelegations(sheetId: string) {
  return useQuery({
    queryKey: delegationsKey(sheetId),
    queryFn: () => getJson<DelegationView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/delegations`),
  });
}
