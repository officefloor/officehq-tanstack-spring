import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A user name's role on the sheet; a name with none listed is a clerk. A viewer sees everything and may change nothing. */
export type RoleEntry = { user: string; role: 'clerk' | 'steward' | 'viewer' };

export const ROLES = ['clerk', 'steward', 'viewer'] as const;

export const rolesKey = (sheetId: string) => ['sheet', sheetId, 'roles'] as const;

/** The roles given on the sheet, by user name. */
export function useRoles(sheetId: string) {
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<RoleEntry[]>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`),
  });
}
