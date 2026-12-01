import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useSubmitMutation } from '../../api/useSubmitMutation';
import { getJson, postJson, putJson } from '../../api/http';
import { sheetData, useCurrentUser } from '../session/session';
import { useAsOfParam } from '../session/AsOf';
import type { CapStep } from '../claims/claims';

/** A user's role on a sheet: a clerk (the default for any name) settles a claim only when its due
 *  is within the clerk limit; a steward settles anything; a viewer sees everything and may change
 *  nothing (the server refuses each change); a restricted user may do what a clerk does, but sees on
 *  the people list only the people of the crews they lead or belong to and themselves. */
export const ROLES = ['clerk', 'steward', 'viewer', 'restricted'] as const;
/** A version of the sheet's policy: its number (from 1, in the order made), the setting whose change
 *  made it, and that change's from-date (null: none, it counts on every date). */
export type PolicyVersion = { number: number; key: string; from: string | null };

/** The policy version in force on a date (YYYY-MM-DD): the number of versions whose from-date is on or
 *  before it (a version with no from-date always counts). */
export function policyVersionOn(versions: PolicyVersion[] | undefined, date: string): number {
  return (versions ?? []).filter((v) => v.from === null || v.from <= date).length;
}

export type RoleAssignment = { user: string; role: string };
/** The sheet's settings: the clerk limit with two decimals (null for no limit), and the floor with
 *  two decimals: the least a claim's live due may be. */
export type Settings = { clerkLimit: string | null; floor: string;
  /** The cap with two decimals ('' when blank: none): the most a person's due-total may be. */
  cap: string;
  /** The cap's history, earliest from-date first: a person's cap is the one in force on the date of
   *  their latest claim that counts. */
  caps?: CapStep[];
  /** The policy versions, in the order made: every change to the rounding mode, the floor, the cap, the
   *  terms, the late percent or the clerk limit is a new one. */
  policyVersions?: PolicyVersion[];
  /** The current policy version: how many have been made (0 when none). */
  policyVersion?: number;
  /** The proof threshold with two decimals ('' when blank: none): a claim due above it is settled or
   *  approved only with a proof. */
  proofThreshold: string;
  /** The note threshold with two decimals ('' when blank: none): a claim due above it is opened only
   *  with a note. */
  noteThreshold: string;
  /** The review threshold with two decimals ('' when blank: none): a claim due above the one in force on
   *  its date goes to REVIEW when opened, for a steward to review. */
  reviewThreshold?: string;
  /** The rounding mode in force on the sheet's today ('half-up' or 'half-even'; '' when blank: none, the
   *  policy date decides). A claim with a mode in force on its date rounds its live figures by it. */
  rounding?: string;
  /** The terms: a claim is due by the this-many-th business day after its date (weekends and holidays skipped). */
  terms: string;
  /** The late percent (two decimals): an overdue claim's due gains this percent of its figure for
   *  every full 30 days it is overdue. */
  latePct: string;
  /** The policy date as set ('' when blank: the sheet's today is in force). A claim dated before it
   *  rounds half up, one dated on or after it half to even. */
  policyDate: string;
  /** The period numbering from-date ('' when blank: off). While set and the sheet's today is on or
   *  after it, a claim opened is numbered within its period. */
  periodNumberingFrom: string;
  /** The entry date ('' when blank: off). While set, it is the default date of a new claim in place
   *  of the sheet's today. Not dated. */
  entryDate: string;
  /** The grace days ('' when blank: off): when the sheet's today is changed, an open period whose
   *  to-date plus these days is before the new today is closed. Not dated. */
  graceDays: string;
  /** The escalation gap in days ('' when blank: off): reminding a claim whose previous reminder was
   *  at least this many days before the sheet's today escalates it, once per claim. Not dated. */
  escalateAfter?: string;
  /** The review SLA in days ('' when blank: none): a REVIEW claim whose review day plus these days
   *  is before the sheet's today is review-late. Not dated. */
  reviewSla?: string;
  /** The pending SLA in days ('' when blank: none): a PENDING claim whose pending day plus these days
   *  is before the sheet's today is pending-late. Not dated. */
  pendingSla?: string;
  /** The most OPEN or PENDING claims a person may have ('' when blank: none): opening one more is
   *  refused. Not dated. */
  maxOpen?: string;
  /** The mid score threshold, a whole number ('' when blank). Not dated. */
  scoreMid?: string;
  /** The high score threshold, a whole number ('' when blank). Not dated. While both are set each
   *  person shows a band. */
  scoreHigh?: string;
  /** The score log switch: 'on', or '' when blank (off). While on, changing the sheet's today logs
   *  each person's score on the day being left. Not dated. */
  scoreLog?: string;
  /** The proof kinds, comma separated ('' when blank: none): a claim above the proof threshold needs
   *  at least one proof of each before it is settled or approved. Not dated. */
  proofKinds?: string;
  /** The default grade ('' when blank: A): the grade a person added by the quick-add bar, or by an
   *  import line with a blank grade, takes. Not dated. */
  defaultGrade?: string;
  /** The pot with two decimals ('' when blank: none): shared out among each balanced pool's members
   *  by their shares. Not dated. */
  pot: string;
  /** The alert threshold with two decimals ('' when blank: off): a person whose due-total a change
   *  takes above it is alerted. Not dated. */
  alertThreshold?: string;
  /** The parent sheet's id ('' when blank: none): a grade with no rate in force on a date on this
   *  sheet takes its parent's rate (then the parent's parent, up to three levels up). Not dated. */
  parent?: string;
  /** The fiscal year start month (1 to 12; 1 unless set): a fiscal year runs twelve months from the
   *  first day of this month, named FY<yyyy> by the calendar year that day falls in. Not dated. */
  fiscalStartMonth?: string;
  /** Each grade's own terms in days, by grade; a grade not here uses the sheet's terms. */
  gradeTerms: Record<string, string>;
  /** Each grade's grace days in force on the sheet's today, by grade; a grade not here has none. */
  gradeGrace?: Record<string, string>;
  /** Each grade's own proof threshold (two decimals) in force on the sheet's today, by grade; a grade
   *  not here uses the sheet's proof threshold. */
  gradeProofThreshold?: Record<string, string>;
  /** Each grade's own clerk limit (two decimals) in force on the sheet's today, by grade; a grade
   *  not here uses the sheet's clerk limit. */
  gradeClerkLimit?: Record<string, string>;
  /** The permission matrix: for each action, the roles (comma separated) that may take it; '' when
   *  blank (the standing rule). */
  permissions: Record<string, string> };
/** The settings to save: a setting left out is left as it is. A grade's terms given blank are
 *  cleared (the grade then uses the sheet's terms). */
export type SettingsFields = { cap?: string; proofThreshold?: string; noteThreshold?: string; reviewThreshold?: string; rounding?: string; clerkLimit?: string; floor?: string; terms?: string; latePct?: string; policyDate?: string; periodNumberingFrom?: string; entryDate?: string; graceDays?: string; escalateAfter?: string; reviewSla?: string; pendingSla?: string; maxOpen?: string; scoreMid?: string; scoreHigh?: string; scoreLog?: string; proofKinds?: string; defaultGrade?: string; pot?: string; alertThreshold?: string; parent?: string; fiscalStartMonth?: string;
  gradeTerms?: Record<string, string>;
  /** Grace days to save, by grade (blank: none). */
  gradeGrace?: Record<string, string>;
  /** Proof thresholds to save, by grade (blank: none, the sheet's is used). */
  gradeProofThreshold?: Record<string, string>;
  /** Clerk limits to save, by grade (blank: none, the sheet's is used). */
  gradeClerkLimit?: Record<string, string>;
  /** Permission matrix entries to save, by action (blank: the standing rule). */
  permissions?: Record<string, string>;
  /** The from-date of each dated setting saved, by key (floor, late-pct, terms, terms-<grade>, grace-<grade>,
   *  clerk-limit, clerk-limit-<grade>, cap, proof-threshold, proof-threshold-<grade>, note-threshold, rounding, review-threshold); a key not here is saved from the sheet's today. */
  from?: Record<string, string> };

/** The actions the permission matrix governs, and the roles that take each by the standing rule. */
export const PERM_ACTIONS = ['open', 'settle', 'void', 'reassign', 'close', 'reopen', 'today'] as const;
export const PERM_STANDING: Record<string, string> = {
  open: 'clerk,steward,restricted', settle: 'clerk,steward,restricted', void: 'clerk,steward,restricted', close: 'clerk,steward,restricted',
  reassign: 'steward', reopen: 'steward', today: 'clerk,steward,restricted',
};

/** A permission matrix entry as entered: a comma separated list of roles, or blank for the standing rule. */
export function validRoles(value: string): boolean {
  if (value.trim() === '') return true;
  return value.split(',').every((r) => (ROLES as readonly string[]).includes(r.trim()));
}

/** A from-date as entered: a date (YYYY-MM-DD), or blank for the sheet's today. */
export const FROM_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

/** A grade's own terms as entered: a whole number of days, 0 or more, or blank for the sheet's terms. */
export const GRADE_TERMS = /^(\d{1,5})?$/;

/** A fiscal year start month as entered: a month number, 1 to 12. */
export const FISCAL_START_MONTH = /^(0?[1-9]|1[0-2])$/;

/** Grace days as entered: a whole number of days, 0 or more, or blank for off. */
export const GRACE_DAYS = /^(\d{1,5})?$/;
/** A score threshold: a whole number (may be negative), or blank. */
export const SCORE = /^(-?\d{1,9})?$/;

/** A period numbering from-date as entered: a date (YYYY-MM-DD), or blank for off. */
export const PERIOD_NUMBERING_FROM = /^(\d{4}-\d{2}-\d{2})?$/;

/** A policy date as entered: a date (YYYY-MM-DD), or blank for the sheet's today. */
export const POLICY_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

/** A late percent as entered: a number 0.00 or more with up to two decimals. */
export const LATE_PCT = /^\d{1,5}(\.\d{1,2})?$/;

/** Terms as entered: a whole number of days, 0 or more. */
export const TERMS = /^\d{1,5}$/;

/** A floor as entered: a number 0.00 or more with up to two decimals. */
export const FLOOR = /^\d{1,15}(\.\d{1,2})?$/;

/** A cap as entered: a number 0.00 or more with up to two decimals, or blank for none. */
export const CAP = /^(\d{1,15}(\.\d{1,2})?)?$/;

/** Proof kinds as entered: a comma separated list of receipt and photo, or blank for none. */
export const PROOF_KINDS_LIST = /^(\s*(receipt|photo)\s*(,\s*(receipt|photo)\s*)*)?$/;

/** A proof threshold as entered: a number 0.00 or more with up to two decimals, or blank for none. */
export const PROOF_THRESHOLD = /^(\d{1,15}(\.\d{1,2})?)?$/;

/** A note threshold as entered: a number 0.00 or more with up to two decimals, or blank for none. */
export const NOTE_THRESHOLD = /^(\d{1,15}(\.\d{1,2})?)?$/;

/** A rounding mode as entered: half-up or half-even, or blank for none. */
export const ROUNDING = /^(half-up|half-even)?$/;

/** A pot as entered: a number of 0.00 or more with up to two decimals, or blank for none. */
export const POT = /^(\d{1,15}(\.\d{1,2})?)?$/;
/** An alert threshold as entered: a number of 0.00 or more with up to two decimals, or blank for off. */
export const ALERT_THRESHOLD = /^(\d{1,15}(\.\d{1,2})?)?$/;

/** A clerk limit as entered: a number 0.00 or more with up to two decimals, or blank for none. */
export const LIMIT = /^(\d{1,15}(\.\d{1,2})?)?$/;

const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;

/** The sheet's role assignments, by user name. Under an as-of date, those in force at the end of that
 *  day (the server answers so). */
export function useRoles(sheet: string) {
  const [asOf] = useAsOfParam();
  return useQuery({
    queryKey: ['roles', sheet, asOf ?? ''],
    queryFn: () => getJson<RoleAssignment[]>(`${sheetPath(sheet)}/roles`),
  });
}

/** Assign a role to a user name. */
export function useSetRole(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: ({ name, role }: { name: string; role: string }) =>
      putJson<RoleAssignment>(`${sheetPath(sheet)}/roles`, { user, name, role }),
    onSuccess: () => Promise.all([client.invalidateQueries({ queryKey: ['roles', sheet] }),
      client.invalidateQueries({ queryKey: ['role', sheet] })]),
  });
}

/** The sheet's settings. */
export function useSettings(sheet: string) {
  return useQuery({
    queryKey: ['settings', sheet],
    queryFn: () => getJson<Settings>(`${sheetPath(sheet)}/settings`),
  });
}

/** Save the sheet's settings. */
export function useSaveSettings(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (s: SettingsFields) => putJson<Settings>(`${sheetPath(sheet)}/settings`, { user, ...s }),
    onSuccess: (saved) => {
      client.setQueryData(['settings', sheet], saved);
      // a dated setting moves the figures of the claims dated on or after it: re-read the sheet's data
      return client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) });
    },
  });
}

/** A steward's delegation of the steward role to a user, from a date to a date, inclusive. */
export type Delegation = { id: number; user: string; steward: string; from: string; to: string };

/** A delegation date as entered: a date (YYYY-MM-DD); a blank from-date is the sheet's today. */
export const DELEGATE_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** The sheet's delegations of the steward role, in the order they were made. */
export function useDelegations(sheet: string) {
  return useQuery({
    queryKey: ['delegations', sheet],
    queryFn: () => getJson<Delegation[]>(`${sheetPath(sheet)}/delegations`),
  });
}

/** Delegate the steward role to a user; refused for anyone but a steward. */
export function useDelegate(sheet: string) {
  const [user] = useCurrentUser();
  const client = useQueryClient();
  return useSubmitMutation({
    mutationFn: (d: { name: string; from: string; to: string }) =>
      postJson<Delegation>(`${sheetPath(sheet)}/delegations`, { user, ...d }),
    // the delegate may now act as a steward: re-read everything kept under the sheet
    onSuccess: () => client.invalidateQueries({ predicate: (q) => sheetData(q.queryKey, sheet) }),
  });
}

/** The signed-in user's role on the sheet (clerk unless assigned another; steward while a delegation
 *  holds the sheet's today). Under an as-of date, the role the user had then (the server answers so). */
export function useMyRole(sheet: string) {
  const [user] = useCurrentUser();
  const [asOf] = useAsOfParam();
  return useQuery({
    queryKey: ['role', sheet, user, asOf ?? ''],
    queryFn: () => getJson<RoleAssignment>(`${sheetPath(sheet)}/role?user=${encodeURIComponent(user)}`),
    enabled: user !== '',
  });
}

/** A policy version as the policy viewer shows it: its number, the setting it changed, its from-date
 *  (null: none, it counts from the start), its value (null: blank) and how many of the sheet's claims
 *  have it as their policy version (the version in force on the claim's date). */
export type PolicyLine = { number: number; key: string; from: string | null; value: string | null; claims: number };

/** The sheet's policy versions, oldest first, with their claim counts. Keyed under the sheet's claims, so
 *  every claim change re-reads it (and every settings save, which re-reads all of the sheet's data). */
export function usePolicyLines(sheet: string) {
  return useQuery({
    queryKey: ['claims', sheet, 'policy-versions'],
    queryFn: () => getJson<PolicyLine[]>(`${sheetPath(sheet)}/policy-versions`),
  });
}
