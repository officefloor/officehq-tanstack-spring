import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A user's role on the sheet: a name with none set is a clerk. */
export type RoleAssignment = { user: string; role: string };
/** The sheet's settings: the clerk limit (two decimals), null for no limit; the floor (two decimals);
 *  the terms (whole days: a claim's due-by is its date plus them); the late percent (two decimals:
 *  an overdue claim gains it of its figure for every full 30 days overdue); the policy date
 *  (yyyy-mm-dd: a claim dated before it rounds half up, on or after it half to even), null when
 *  blank (the sheet's today); the period numbering from-date (yyyy-mm-dd: on or after it a claim
 *  opened is numbered within its period), null when blank (off); the terms of grade A, B and C
 *  (whole days), null when the grade has none of its own and uses the sheet's terms. A claim's
 *  due-by is fixed when it is created, from the terms of its person's grade on its date; the cap
 *  (two decimals: a person's due-total is at most it), null when blank (none). */
export type Settings = { clerkLimit: string | null; floor: string; terms: number; latePct: string; policyDate: string | null;
  periodNumberingFrom: string | null; termsA: number | null; termsB: number | null; termsC: number | null; cap: string | null };
/** The settings to save: each one given is saved, one left out is unchanged. */
export type SettingsInput = { clerkLimit?: string; floor?: string; terms?: string; latePct?: string; policyDate?: string; periodNumberingFrom?: string;
  termsA?: string; termsB?: string; termsC?: string; cap?: string };

const sheetPath = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;
const rolesKey = (sheetId: string) => ['sheet', sheetId, 'roles'];
const settingsKey = (sheetId: string) => ['sheet', sheetId, 'settings'];

/** The roles set on the sheet, by user name, under ['sheet', id, 'roles']. */
export function useRoles(sheetId: string) {
  return useQuery({ queryKey: rolesKey(sheetId), queryFn: () => getJson<RoleAssignment[]>(`${sheetPath(sheetId)}/roles`) });
}

/** Give a user a role; a role other than clerk or steward, or a blank name, is refused (400). */
export function useSetRole(sheetId: string) {
  return useMutation({
    mutationFn: (input: RoleAssignment) => putJson<RoleAssignment>(`${sheetPath(sheetId)}/roles`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: rolesKey(sheetId) });
    },
  });
}

/** The sheet's settings, under ['sheet', id, 'settings']. */
export function useSettings(sheetId: string) {
  return useQuery({ queryKey: settingsKey(sheetId), queryFn: () => getJson<Settings>(`${sheetPath(sheetId)}/settings`) });
}

/**
 * Save the settings given; a clerk limit that is not blank or a number with up to two decimals, or
 * a floor that is not a number with up to two decimals, or terms that are not a whole number of
 * days, or a late percent that is not a number with up to two decimals, or a policy date that is
 * neither blank nor a yyyy-mm-dd date, or a period numbering from-date that is neither blank nor a
 * yyyy-mm-dd date, or a grade's terms that are neither blank nor a whole number of days, is
 * refused (400).
 */
export function useSaveSettings(sheetId: string) {
  return useMutation({
    mutationFn: (input: SettingsInput) => putJson<Settings>(`${sheetPath(sheetId)}/settings`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: settingsKey(sheetId) });
    },
  });
}
