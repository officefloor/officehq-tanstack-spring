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
  /** The default date of a new claim in place of the sheet's today; null when blank (off). */
  entryDate?: string | null;
  /** Grace days, or null when blank (off): when the sheet's today changes, every open period whose
   *  to-date plus these days is before the new today is closed. */
  graceDays?: number | null;
  /** The escalation gap in days, or null when blank (off): reminding a claim whose previous reminder
   *  was at least this many days before the sheet's today escalates it, once per claim. */
  escalateAfter?: number | null;
  /** The review SLA in days, or null when blank (none): a claim in REVIEW whose review day plus
   *  these days is before the sheet's today is late for review. Not dated. */
  reviewSla?: number | null;
  /** The pending SLA in days, or null when blank (none): a PENDING claim whose pending day plus
   *  these days is before the sheet's today is pending late. Not dated. */
  pendingSla?: number | null;
  /** The most OPEN or PENDING claims a person may hold at once, or null when blank (none). Not dated. */
  maxOpen?: number | null;
  /** The mid score threshold (a whole number), or null when blank. Not dated. */
  scoreMid?: number | null;
  /** The high score threshold (a whole number), or null when blank. Not dated. */
  scoreHigh?: number | null;
  /** The score log switch: "on", or null when blank (off). Not dated. */
  scoreLog?: string | null;
  /** Each grade's own terms in days, or null when the grade uses the sheet's terms. */
  gradeTerms: Record<string, number | null>;
  /** Each grade's grace days in force on the sheet's today, or null for none: a claim whose person's
   *  grade on its date has grace then is overdue only once its due-by plus the grace is past. */
  gradeGrace?: Record<string, number | null>;
  /** The fiscal year start month, 1 to 12 (1 unless set): fiscal year FY<yyyy> starts on its first day in yyyy. */
  fiscalStartMonth?: number;
  /** The pot (two decimals), or null when blank (none): each member of a balanced pool cuts it. */
  pot?: string | null;
  /** The alert threshold (two decimals), or null when blank (off): a person whose due-total crosses
   *  above it is alerted in the audit. Not dated. */
  alertThreshold?: string | null;
  /** The proof kinds (comma separated: receipt, photo), or null when blank (none): while set, a
   *  claim above the proof threshold needs a proof of each listed kind to settle. Not dated. */
  proofKinds?: string | null;
  /** The default grade, or null when blank (A): a quick-added person, or an imported line with a
   *  blank grade, takes it. Not dated; changing it changes no one. */
  defaultGrade?: string | null;
  /** The parent sheet's id, or null when none: a grade with no rate in force on a date here takes
   *  the parent's (then its parent's, up to three levels up). */
  parent?: string | null;
  /** The cap (two decimals), or null when blank (no cap): a person's due-total is at most it. */
  cap: string | null;
  /** The proof threshold (two decimals), or null when blank (none): a claim whose due is above the
   *  threshold in force on its date cannot be settled or approved while it has no proofs. */
  proofThreshold: string | null;
  /** Each grade's proof threshold (two decimals) in force on the sheet's today, or null when none is
   *  set: a claim whose person's grade on its date has one then uses it in place of the sheet's. */
  gradeProofThreshold?: Record<string, string | null>;
  /** Each grade's clerk limit (two decimals) in force on the sheet's today, or null when none is
   *  set: a clerk settling a claim whose person has that grade is held to it in place of the sheet's. */
  gradeClerkLimit?: Record<string, string | null>;
  /** The note threshold (two decimals), or null when blank (none): a claim whose due is above the
   *  threshold in force on its date cannot be opened with an empty note. */
  noteThreshold?: string | null;
  /** The review threshold (two decimals), or null when blank (none): a claim whose due is above the
   *  threshold in force on its date goes to REVIEW when opened, for a steward to review. */
  reviewThreshold?: string | null;
  /** The rounding mode in force on the sheet's today (half-up or half-even), or null when blank
   *  (none): a claim whose date has one in force rounds its live figures by it, else by the policy date. */
  rounding?: string | null;
  /** Every value recorded for each dated key (floor, late-pct, terms, terms-A.., grace-A.., clerk-limit, clerk-limit-A.., cap,
   *  proof-threshold, proof-threshold-A.., note-threshold, review-threshold, rounding),
   *  by from-date ascending; a null value is blank. */
  dated?: Record<string, DatedValue[]>;
  /** The permission matrix: each action's roles as a comma separated list, blank for the standing
   *  rule (open, settle, void and close by clerk and steward; reassign and reopen by steward; today by anyone but a viewer). */
  permissions?: Record<string, string>;
  /** The current policy version's number (0 before any): every change to a policy setting
   *  (rounding, floor, cap, terms, late percent, clerk limit) is a new version, numbered from 1. */
  policyVersion?: number;
  /** Each policy version's from-date (yyyy-mm-dd) in number order; null counts always. */
  policyVersions?: (string | null)[] };

/** The policy version in force on a day (a claim's date): the number of versions whose from-date
 *  is on or before it, a version with no from-date counting always. */
export function policyVersionOn(settings: Settings | undefined, day: string): number {
  return (settings?.policyVersions ?? []).filter((from) => from === null || from <= day).length;
}

/** A dated setting's value from its from-date (yyyy-mm-dd). */
export type DatedValue = { from: string; value: string | null };

/** The value of a dated key in force on a day: the one with the latest from-date on or before it,
 *  else `start` (the sheet's starting value). */
export function valueOn(settings: Settings | undefined, key: string, day: string, start: string | null): string | null {
  let found: DatedValue | undefined;
  for (const d of settings?.dated?.[key] ?? []) {
    if (d.from <= day && (found === undefined || d.from > found.from)) found = d;
  }
  return found === undefined ? start : found.value;
}

/** The rounding modes a sheet can be set to (blank: none). */
export const ROUNDING_MODES = ['half-up', 'half-even'] as const;

/** The grades a person can hold, each of which may have terms of its own. */
export const GRADES = ['A', 'B', 'C'] as const;

/** The late percent a new sheet starts with. */
export const DEFAULT_LATE_PCT = '0.00';

/** The terms a new sheet starts with, in days. */
export const DEFAULT_TERMS = 14;

/** A number of days as entered: a whole number, 0 or more. */
export const DAYS = /^\d{1,5}$/;

/** The fiscal year (FY<yyyy>) a day (yyyy-mm-dd) falls in: named by the calendar year its first day falls in. */
export function fiscalYearOf(day: string, startMonth: number): string {
  const year = Number(day.slice(0, 4));
  const month = Number(day.slice(5, 7));
  return `FY${month >= startMonth ? year : year - 1}`;
}

/** The roles a user name can be given. */
export const ROLES = ['clerk', 'steward', 'viewer', 'restricted'] as const;

/** The actions the permission matrix governs; each is the setting perm-<action>. */
export const PERM_ACTIONS = ['open', 'settle', 'void', 'reassign', 'close', 'reopen', 'today'] as const;

/** A roles list as entered: blank, or roles separated by commas. */
export function isRolesList(v: string): boolean {
  const t = v.trim();
  if (t === '') return true;
  return t.split(',').every((r) => (ROLES as readonly string[]).includes(r.trim().toLowerCase()));
}

/** The query key for the sheet's settings; loading the sheet resets everything under ['sheet', id]. */
export const settingsKey = (sheetId: string) => ['sheet', sheetId, 'settings'] as const;

/** The query for the sheet's settings and roles. */
export const settingsQuery = (sheetId: string) => ({
  queryKey: settingsKey(sheetId),
  queryFn: () => getJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`),
});

export function useSettings(sheetId: string) {
  return useQuery(settingsQuery(sheetId));
}
