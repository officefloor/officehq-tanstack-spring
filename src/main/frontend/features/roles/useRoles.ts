import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A user name's role on the sheet; a name with none listed is a clerk. */
export type RoleEntry = { user: string; role: 'clerk' | 'steward' };

export const ROLES = ['clerk', 'steward'] as const;

export const rolesKey = (sheetId: string) => ['sheet', sheetId, 'roles'] as const;

/** The roles given on the sheet, by user name. */
export function useRoles(sheetId: string) {
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<RoleEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`),
  });
}
