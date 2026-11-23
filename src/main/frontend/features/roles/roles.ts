import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A role given to a user name on the sheet; any name not listed is a clerk. */
export type RoleView = { user: string; role: string };

/** The sheet's settings: the clerk limit (two decimals, null for no limit), the roles given, and the
 *  floor (two decimals) a claim's live due is raised to. */
export type Settings = { clerkLimit: string | null; roles: RoleView[]; floor: string };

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
