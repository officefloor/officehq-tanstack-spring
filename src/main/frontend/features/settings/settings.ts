import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** The sheet's settings by key; a blank setting is null (a blank clerk limit: no limit). */
export type Settings = { values: Record<string, string | null> };

/** A role the sheet gives a user name; a name with none is a clerk. */
export type RoleRow = { user: string; role: string };

export const SETTING_KEYS = ['clerk-limit', 'floor'] as const;

/** The floor a sheet starts with. */
export const DEFAULT_FLOOR = '1.00';
export const ROLES = ['clerk', 'steward'] as const;

/** Under ['sheet', id], so loading the sheet re-reads them from the store. */
export const settingsKey = (sheet: string) => ['sheet', sheet, 'settings'] as const;
export const rolesKey = (sheet: string) => ['sheet', sheet, 'roles'] as const;

export function useSettings(sheet: string) {
  return useQuery({
    queryKey: settingsKey(sheet),
    queryFn: () => getJson<Settings>(`/api/sheets/${encodeURIComponent(sheet)}/settings`),
  });
}

export function useRoles(sheet: string) {
  return useQuery({
    queryKey: rolesKey(sheet),
    queryFn: () => getJson<RoleRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/roles`),
  });
}

/** A clerk limit the form accepts: blank (no limit) or an amount with up to two decimals. */
export const LIMIT = /^(\d{1,10}(\.\d{1,2})?)?$/;

/** A floor the form accepts: an amount with up to two decimals. */
export const FLOOR = /^\d{1,10}(\.\d{1,2})?$/;

/** The sheet's floor: the least live due a claim has, as shown (two decimals). */
export function useFloor(sheet: string): string {
  return useSettings(sheet).data?.values['floor'] ?? DEFAULT_FLOOR;
}
