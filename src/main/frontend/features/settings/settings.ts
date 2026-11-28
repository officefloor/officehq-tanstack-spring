import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { Late } from '../rates/rates';
import { useSheetToday } from '../sheet/today';

/** The sheet's settings by key; a blank setting is null (a blank clerk limit: no limit). */
export type Settings = { values: Record<string, string | null> };

/** A role the sheet gives a user name; a name with none is a clerk. */
export type RoleRow = { user: string; role: string };

export const SETTING_KEYS = ['clerk-limit', 'cap', 'floor', 'terms', 'terms-A', 'terms-B', 'terms-C', 'late-pct', 'policy-date', 'period-numbering-from'] as const;

/** The floor a sheet starts with. */
export const DEFAULT_FLOOR = '1.00';

/** The terms a sheet starts with: a claim is due by its date plus this many days. */
export const DEFAULT_TERMS = '14';
/** The late percent a sheet starts with. */
export const DEFAULT_LATE_PCT = '0.00';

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

/** A cap the form accepts: blank (no cap) or an amount with up to two decimals. */
export const CAP = LIMIT;

/** The sheet's cap: the most a person's due-total comes to (two decimals); undefined when blank (no cap). */
export function useCap(sheet: string): string | undefined {
  return useSettings(sheet).data?.values['cap'] ?? undefined;
}

/** A floor the form accepts: an amount with up to two decimals. */
export const FLOOR = /^\d{1,10}(\.\d{1,2})?$/;

/** The sheet's floor: the least live due a claim has, as shown (two decimals). */
export function useFloor(sheet: string): string {
  return useSettings(sheet).data?.values['floor'] ?? DEFAULT_FLOOR;
}

/** Terms the form accepts: a whole number of days. */
export const TERMS = /^\d{1,4}$/;

/** The sheet's terms in days: a claim is due by its date plus these. */
export function useTerms(sheet: string): number {
  return Number(useSettings(sheet).data?.values['terms'] ?? DEFAULT_TERMS);
}

/** A grade's own terms the form accepts: blank (the sheet's terms) or a whole number of days. */
export const GRADE_TERMS = /^(\d{1,4})?$/;

/** A late percent the form accepts: a percent with up to two decimals. */
export const LATE_PCT = /^\d{1,5}(\.\d{1,2})?$/;

/** A policy date the form accepts: blank (the sheet's today) or a date YYYY-MM-DD. */
export const POLICY_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

/** A period-numbering-from date the form accepts: blank (off) or a date YYYY-MM-DD. */
export const PERIOD_NUMBERING_FROM = /^(\d{4}-\d{2}-\d{2})?$/;

/** What a claim's live figures are worked from: the sheet's late percent, terms and today (for its late charge), and its
 *  policy date (blank: the sheet's today), which decides how each claim rounds. */
export function useLate(sheet: string): Late {
  const settings = useSettings(sheet).data?.values;
  const pct = settings?.['late-pct'] ?? DEFAULT_LATE_PCT;
  const today = useSheetToday(sheet);
  const policyDate = settings?.['policy-date'] || today;
  return { pct, terms: useTerms(sheet), today, policyDate };
}
