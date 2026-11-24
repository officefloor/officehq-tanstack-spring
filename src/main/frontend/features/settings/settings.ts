import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey } from '../sheet/sheet';

/** The sheet's settings: the clerk limit with two decimals ("1.50"); null when there is no limit. */
export type Settings = { clerkLimit: string | null };

/** The role a user name has on the sheet. A name with no role set is a clerk. */
export type Role = { user: string; role: string };

export const ROLES = ['clerk', 'steward'] as const;

/** Under the sheet's key, so loading the sheet re-reads them. */
export const settingsKey = (sheetId: string) => [...sheetKey(sheetId), 'settings'] as const;
export const rolesKey = (sheetId: string) => [...sheetKey(sheetId), 'roles'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

export function setClerkLimit(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/clerk-limit`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

export function setRole(sheetId: string, name: string, role: string, user: string): Promise<Role> {
  return putJson<Role>(`${base(sheetId)}/roles/${encodeURIComponent(name.trim())}`, { role: role.trim() }, asUser(user));
}

export function useSettings(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<Settings>(`${base(sheetId)}/settings`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

export function useRoles(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<Role[]>(`${base(sheetId)}/roles`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** The role a user name has: clerk unless set otherwise. */
export function roleOf(roles: Role[] | undefined, name: string): string {
  return roles?.find((r) => r.user === name)?.role ?? 'clerk';
}
