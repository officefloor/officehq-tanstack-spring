import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A role given to a user name on the sheet; any name not listed is a clerk. */
export type RoleView = { user: string; role: string };

/** The sheet's settings: the clerk limit (two decimals, null for no limit), the roles given, and the
 *  floor (two decimals) a claim's live due is raised to, and the terms in days (a claim's due-by is its
 *  date plus these). */
export type Settings = { clerkLimit: string | null; roles: RoleView[]; floor: string; terms: number };

/** The terms a new sheet starts with, in days. */
export const DEFAULT_TERMS = 14;

/** A number of days as entered: a whole number, 0 or more. */
export const DAYS = /^\d{1,5}$/;

/** The roles a user name can be given. */
export const ROLES = ['clerk', 'steward'] as const;

/** The query key for the sheet's settings; loading the sheet resets everything under ['sheet', id]. */
export const settingsKey = (sheetId: string) => ['sheet', sheetId, 'settings'] as const;

export function useSettings(sheetId: string) {
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`),
  });
}
