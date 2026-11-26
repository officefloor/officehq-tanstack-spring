import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A user name given a role on the sheet; any name without one is a clerk. */
export type RoleView = { name: string; role: 'clerk' | 'steward' };

/** The sheet's settings; `clerkLimit` has two decimals, or is null for no limit; `floor` has two decimals; `terms` is a number of days; `latePct` has two decimals; `policyDate` is null when blank (the sheet's today); `periodNumberingFrom` is null when blank (off); `termsA`, `termsB` and `termsC` are a grade's own terms in days, null when it uses the sheet's terms; `cap` has two decimals, or is null for no cap. */
export type SettingsView = { clerkLimit: string | null; floor: string; terms: number; latePct: string; policyDate: string | null; periodNumberingFrom: string | null; termsA: number | null; termsB: number | null; termsC: number | null; cap: string | null };

export const rolesKey = (sheetId: string) => ['sheet', sheetId, 'roles'] as const;
export const settingsKey = (sheetId: string) => ['sheet', sheetId, 'settings'] as const;

// Keyed under the sheet, so re-loading the sheet re-reads them.
export function useRoles(sheetId: string) {
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<RoleView[]>(`/api/sheets/${encodeURIComponent(sheetId)}/roles`),
  });
}

export function useSettings(sheetId: string) {
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<SettingsView>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`),
  });
}
