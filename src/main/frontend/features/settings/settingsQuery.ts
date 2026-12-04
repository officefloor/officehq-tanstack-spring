import { useQuery } from '@tanstack/react-query';
import { getJson, putJson } from '../../api/http';
import { sheetKey } from '../sheet/sheetQuery';

/** A role a user name holds on the sheet; any name without one is a clerk. */
export type RoleRow = { user: string; role: string };

/** The sheet's settings: the clerk limit (two decimals), or null for no limit; the floor (two
 *  decimals) a claim's live due is raised to; the terms (days) a claim is due by after its date. */
export type Settings = { clerkLimit: string | null; floor: string; terms: number };

export const ROLES = ['clerk', 'steward'] as const;

// Kept under the sheet's key, so (re-)loading a sheet drops them and re-reads them from the store.
export const rolesKey = (sheetId: string) => [...sheetKey(sheetId), 'roles'] as const;
export const settingsKey = (sheetId: string) => [...sheetKey(sheetId), 'settings'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

export function useRoles(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<RoleRow[]>(`${base(sheetId)}/roles`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

export function setRole(sheetId: string, name: string, role: string, user: string) {
  return putJson<RoleRow>(`${base(sheetId)}/roles/${encodeURIComponent(name)}`, { role }, user);
}

export function useSettings(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<Settings>(`${base(sheetId)}/settings`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** The settings the form changed: an absent key is left as it is; a blank clerk limit means no limit. */
export type SettingsChange = { clerkLimit?: string; floor?: string; terms?: string };

/** Save the settings the form changed. */
export function saveSettings(sheetId: string, change: SettingsChange, user: string) {
  return putJson<Settings>(
    `${base(sheetId)}/settings`,
    {
      clerkLimit: change.clerkLimit ? change.clerkLimit : null,
      keepClerkLimit: change.clerkLimit === undefined,
      floor: change.floor === undefined ? null : change.floor,
      terms: change.terms === undefined ? null : Number(change.terms),
    },
    user,
  );
}

/** The sheet's floor, once its settings are loaded. */
export function useFloor(sheetId: string, user: string, enabled = true): string | undefined {
  return useSettings(sheetId, user, enabled).data?.floor;
}

/** The sheet's terms (days), once its settings are loaded. */
export function useTerms(sheetId: string, user: string, enabled = true): number | undefined {
  return useSettings(sheetId, user, enabled).data?.terms;
}

/** A clerk limit as the form takes it: 0.00 or more, with up to two decimals. */
export const LIMIT = /^\d{1,13}(\.\d{1,2})?$/;

/** A floor as the form takes it: 0.00 or more, with up to two decimals. */
export const FLOOR = LIMIT;

/** Terms as the form takes them: a whole number of days, 0 or more. */
export const TERMS = /^\d{1,5}$/;
