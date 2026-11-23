import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';

/** A role given to a user name on the sheet; any name not listed is a clerk. */
export type RoleView = { user: string; role: string };

/** The sheet's settings: the clerk limit (two decimals, null for no limit), the roles given, and the
 *  floor (two decimals) a claim's live due is raised to, and the terms in days (a claim's due-by is its
 *  date plus these), and the late percent (two decimals) an overdue claim gains per full 30 days. */
export type Settings = { clerkLimit: string | null; roles: RoleView[]; floor: string; terms: number; latePct: string;
  /** The policy date (yyyy-mm-dd), or null when blank: the sheet's today then applies. */
  policyDate: string | null;
  /** Period numbering from (yyyy-mm-dd), or null when blank (off): while the sheet's today is on or
   *  after it, a claim opened is numbered within its period (P1-1, or X-1 in no period). */
  periodNumberingFrom: string | null;
  /** Each grade's own terms in days, or null when the grade uses the sheet's terms. */
  gradeTerms: Record<string, number | null>;
  /** The cap (two decimals), or null when blank (no cap): a person's due-total is at most it. */
  cap: string | null };

/** The grades a person can hold, each of which may have terms of its own. */
export const GRADES = ['A', 'B', 'C'] as const;

/** The late percent a new sheet starts with. */
export const DEFAULT_LATE_PCT = '0.00';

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
