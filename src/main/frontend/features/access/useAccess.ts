import { useMutation, useQuery } from '@tanstack/react-query';
import { getJson, postJson, putJson } from '../../api/http';
import { queryClient } from '../../query/queryClient';

/** A user's role on the sheet: a name with none set is a clerk. */
export type RoleAssignment = { user: string; role: string };
/** The sheet's settings: the clerk limit (two decimals), null for no limit; the floor (two decimals);
 *  the terms (whole business days: a claim's due-by is that many business days after its date, skipping weekends and holidays); the late percent (two decimals:
 *  an overdue claim gains it of its figure for every full 30 days overdue); the policy date
 *  (yyyy-mm-dd: a claim dated before it rounds half up, on or after it half to even), null when
 *  blank (the sheet's today); the period numbering from-date (yyyy-mm-dd: on or after it a claim
 *  opened is numbered within its period), null when blank (off); the terms of grade A, B and C
 *  (whole days), null when the grade has none of its own and uses the sheet's terms. A claim's
 *  due-by is fixed when it is created, from the terms of its person's grade on its date; the cap
 *  (two decimals: a person's due-total is at most it), null when blank (none). */
export type Settings = { clerkLimit: string | null; floor: string; terms: number; latePct: string; policyDate: string | null;
  periodNumberingFrom: string | null; termsA: number | null; termsB: number | null; termsC: number | null; cap: string | null;
  proofThreshold: string | null;
  /** The note threshold (two decimals): a claim whose due is above the one in force on its date
   *  cannot be opened with an empty note; null when blank (none). */
  noteThreshold: string | null;
  reviewThreshold: string | null;
  /** Each grade's grace days in force on the sheet's today (whole days, dated like the floor): a
   *  claim whose person's grade on its date has a grace on that date is overdue only once its due-by
   *  plus them is before the sheet's today; null when blank (none). */
  graceA: number | null; graceB: number | null; graceC: number | null;
  /** Each grade's own proof threshold in force on the sheet's today (two decimals, dated like the
   *  floor, key proof-threshold-<grade>): a claim whose person's grade on its date has one set on
   *  that date uses it in place of the sheet's proof threshold; null when blank (none). */
  proofThresholdA: string | null; proofThresholdB: string | null; proofThresholdC: string | null;
  /** Each grade's own clerk limit in force on the sheet's today (two decimals, dated like the floor,
   *  key clerk-limit-<grade>): a claim whose person's grade on the sheet's today has one set on the claim's date uses it
   *  in place of the sheet's clerk limit; null when blank (none). */
  clerkLimitA: string | null; clerkLimitB: string | null; clerkLimitC: string | null;
  /** The grace days (whole days, not dated): an open period closes once its to-date plus them is
   *  before the sheet's today; null when blank (off). */
  graceDays: number | null;
  /** The pot (two decimals, not dated): each balanced pool shares it out among its members as
   *  their cuts; null when blank (none). */
  pot: string | null;
  /** The parent sheet's id (not dated): a grade with no rate in force on a date on this sheet takes
   *  the parent's rate for it, then the parent's parent's, up to three levels up; null when none. */
  parent: string | null;
  /** The entry date (yyyy-mm-dd, not dated): while set, the default date of a new claim (the claim
   *  form, the quick-add bar, a pasted line with a blank date, a correction) in place of the sheet's
   *  today; null when blank (off). */
  entryDate: string | null;
  /** The fiscal year start month (1 to 12, not dated; 1 unless set): a fiscal year FY<yyyy> runs
   *  twelve months from its first day in that month of yyyy. */
  fiscalStartMonth: number;
  /** The alert threshold (two decimals, not dated): a person whose due-total crosses above it is
   *  alerted; null when blank (off). */
  alertThreshold: string | null;
  /** The escalation gap (whole days, not dated): reminding a claim whose previous reminder was at
   *  least this many days before the sheet's today escalates it, once ever; null when blank (off). */
  escalateAfter: number | null;
  /** The review SLA (whole days, not dated): a REVIEW claim whose review day (the sheet's today when
   *  it went to REVIEW) plus it is before the sheet's today is review-late; null when blank (none). */
  reviewSla: number | null;
  /** The pending SLA (whole days, not dated): a PENDING claim whose pending day (the sheet's today when
   *  it last went to PENDING) plus it is before the sheet's today is pending-late; null when blank (none). */
  pendingSla: number | null;
  /** The maximum of open claims per person (whole number, not dated, key max-open): opening a claim
   *  is refused when its person already has that many OPEN or PENDING claims; null when blank (none). */
  maxOpen: number | null;
  /** The score thresholds (whole numbers, not dated, keys score-mid and score-high): while both are
   *  set, each person shows a band (HIGH, MID or LOW); null when blank. */
  scoreMid: number | null;
  scoreHigh: number | null;
  /** The score log switch (not dated, key score-log): while 'on', changing the sheet's today writes
   *  each person's score on the day being left (SCORE lines); null when blank (off). */
  scoreLog: string | null;
  /** The proof kinds (a comma separated list of receipt and photo, not dated, key proof-kinds):
   *  while set, a claim above the proof threshold needs a proof of each kind before it can be
   *  settled or approved; null when blank (none). */
  proofKinds: string | null;
  /** The default grade (A, B or C, not dated, key default-grade): the grade a person the quick-add
   *  bar adds, or an import line with a blank grade, takes; null when blank (A). */
  defaultGrade: string | null;
  /** The rounding mode in force on the sheet's today (half-up or half-even, dated like the floor,
   *  key rounding): a claim whose date has one in force rounds its live figures by it; null when none. */
  rounding: string | null;
  recorded: RecordedSetting[];
  /** The from-date (yyyy-mm-dd) of each policy version, in the order made: every change to the
   *  rounding mode, the floor, the cap, the terms, the late percent or the clerk limit (the sheet's
   *  own) is a new version, numbered from 1. */
  policyVersions: string[];
  /** For each policy version, in the same order: the setting change that made it (from: null for
   *  the start). */
  policyChanges: { key: string; from: string | null; value: string | null }[];
  /** The permission matrix as entered, by action: the roles (comma separated) that may take it;
   *  '' when blank (the standing rule: open, settle, void and close by clerk and steward; reassign
   *  and reopen by steward). Not dated. */
  perms: Record<PermAction, string> };
/** The actions the permission matrix covers. */
export const PERM_ACTIONS = ['open', 'settle', 'void', 'reassign', 'close', 'reopen', 'today'] as const;
export type PermAction = (typeof PERM_ACTIONS)[number];
/** One recorded value of a dated setting (key: clerk-limit, floor, terms, terms-A/B/C, late-pct,
 *  cap): in force from its from-date until a later one; null value: blank. The values shown above
 *  are those in force on the sheet's today. */
export type RecordedSetting = { key: string; from: string; value: string | null };

/** The value of the dated setting in force on the date: the one recorded with the latest from-date
 *  on or before it; `start` (the sheet's starting value, or null for none) before every from-date. */
export function settingOn(settings: Settings | undefined, key: string, date: string, start: string | null): string | null {
  let found: RecordedSetting | undefined;
  for (const r of settings?.recorded ?? []) {
    if (r.key === key && r.from <= date && (found === undefined || r.from > found.from)) found = r;
  }
  return found === undefined ? start : found.value;
}
/** The current policy version: how many versions have been made. */
export function policyVersion(settings: Settings | undefined): number {
  return settings?.policyVersions?.length ?? 0;
}
/** The policy version in force on the date: how many versions are from a date on or before it. */
export function policyVersionOn(settings: Settings | undefined, date: string): number {
  return (settings?.policyVersions ?? []).filter((from) => !from || from <= date).length;
}
/** The grace days of the grade in force on the date (key grace-<grade>); 0 when it has none then. */
export function graceOn(settings: Settings | undefined, grade: string, date: string): number {
  const value = settingOn(settings, `grace-${grade}`, date, null);
  return value === null || value.trim() === '' ? 0 : Number(value);
}
/** The settings to save: each one given is saved, one left out is unchanged. A figure setting (the
 *  clerk limit, the floor, the terms, each grade's terms, the late percent, the cap) is recorded
 *  from its from-date (yyyy-mm-dd; blank: the sheet's today), keeping the values recorded from
 *  other dates. The settings shown are those in force on the sheet's today. */
export type SettingsInput = { clerkLimit?: string; floor?: string; terms?: string; latePct?: string; policyDate?: string; periodNumberingFrom?: string;
  termsA?: string; termsB?: string; termsC?: string; cap?: string; proofThreshold?: string; noteThreshold?: string; reviewThreshold?: string;
  clerkLimitFrom?: string; floorFrom?: string; termsFrom?: string; latePctFrom?: string;
  termsAFrom?: string; termsBFrom?: string; termsCFrom?: string; capFrom?: string; proofThresholdFrom?: string; noteThresholdFrom?: string; reviewThresholdFrom?: string;
  graceDays?: string; entryDate?: string; fiscalStartMonth?: string; alertThreshold?: string; escalateAfter?: string; reviewSla?: string; pendingSla?: string; maxOpen?: string; scoreMid?: string; scoreHigh?: string; scoreLog?: string; proofKinds?: string; defaultGrade?: string; pot?: string; parent?: string;
  graceA?: string; graceB?: string; graceC?: string; graceAFrom?: string; graceBFrom?: string; graceCFrom?: string;
  proofThresholdA?: string; proofThresholdB?: string; proofThresholdC?: string;
  proofThresholdAFrom?: string; proofThresholdBFrom?: string; proofThresholdCFrom?: string;
  clerkLimitA?: string; clerkLimitB?: string; clerkLimitC?: string;
  clerkLimitAFrom?: string; clerkLimitBFrom?: string; clerkLimitCFrom?: string;
  rounding?: string; roundingFrom?: string;
  permOpen?: string; permSettle?: string; permVoid?: string; permReassign?: string; permClose?: string; permReopen?: string; permToday?: string };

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
    onSuccess: () => {
      // a dated floor, late percent or cap moves dues: everything on the sheet is re-read. The
      // save is done once stored: the form is free for the next save while the screen re-reads
      void queryClient.invalidateQueries({ queryKey: ['sheet', sheetId] });
    },
  });
}

/** A steward's delegation of the steward role: while the sheet's today is from `from` to `to`
 *  (yyyy-mm-dd, inclusive) `user` acts as a steward; `by` is the steward who delegated. */
export type Delegation = { id: number; user: string; from: string; to: string; by: string };
/** The delegate form: blank from: the sheet's today; blank to: the from-date. */
export type DelegationInput = { user: string; from: string; to: string };
const delegationsKey = (sheetId: string) => ['sheet', sheetId, 'delegations'];

/** The sheet's delegations, in the order they were made, under ['sheet', id, 'delegations']. */
export function useDelegations(sheetId: string) {
  return useQuery({ queryKey: delegationsKey(sheetId), queryFn: () => getJson<Delegation[]>(`${sheetPath(sheetId)}/delegations`) });
}

/** Delegate the steward role; anyone but a steward (403), or a to-date before the from-date (400), is refused. */
export function useDelegate(sheetId: string) {
  return useMutation({
    mutationFn: (input: DelegationInput) => postJson<Delegation>(`${sheetPath(sheetId)}/delegations`, input),
    onSuccess: async () => {
      await queryClient.invalidateQueries({ queryKey: delegationsKey(sheetId) });
    },
  });
}

/** The role the signed-in user acts in on the sheet (clerk, steward, viewer or restricted; a delegation
 *  covering the sheet's today makes a steward), as of the screen's as-of date when one is set,
 *  under ['sheet', id, 'my-role']. */
export const myRoleQuery = (sheetId: string) => ({
  queryKey: ['sheet', sheetId, 'my-role'],
  queryFn: () => getJson<{ role: string }>(`${sheetPath(sheetId)}/my-role`),
});

export function useMyRole(sheetId: string) {
  return useQuery(myRoleQuery(sheetId));
}
