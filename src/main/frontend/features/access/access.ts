import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { sheetKey } from '../session/session';

/** A role assigned to a user name on the sheet; any other name is a clerk. A viewer sees everything and changes nothing. A restricted user acts as a clerk but sees on the people list only their crews' people and themselves. */
export type RoleAssignment = { user: string; role: 'clerk' | 'steward' | 'viewer' | 'restricted' };

/** The sheet's settings, each dated one as in force on the sheet's today; a blank clerk limit means no limit. The floor is the least a live due can be. */
export type Settings = { clerkLimit: string; floor: string; terms: string; latePct: string; policyDate: string; periodNumberingFrom: string;
  /** The terms in force for each grade (its own, else the sheet's), by grade. */
  gradeTerms: Record<string, string>;
  /** The grace days in force for each grade, by grade; blank: none. */
  gradeGrace: Record<string, string>;
  /** Each grade's own clerk limit in force, by grade; blank: none (the sheet's applies). */
  gradeClerkLimit: Record<string, string>;
  /** Each grade's own proof threshold in force, by grade; blank: none (the sheet's applies). */
  gradeProofThreshold: Record<string, string>;
  /** The most a person's due-total can be; blank: no cap. */
  cap: string;
  /** A claim whose due is above it (on the claim's date) needs a proof to be settled or approved; blank: none. */
  proofThreshold: string;
  /** The roles that may take each action (comma separated), by action; blank: the standing rule. */
  permissions: Record<string, string>;
  /** Grace days: a change of today closes every open period whose to-date plus these days is before it; blank: off. Not dated. */
  graceDays: string;
  /** The escalation gap: reminding a claim last reminded at least this many days before today writes ESCALATE, once per claim; blank: off. Not dated. */
  escalateAfter: string;
  /** The review SLA: a REVIEW claim whose review day plus these days is before today is late; blank: none. Not dated. */
  reviewSla: string;
  /** The pending SLA: a PENDING claim whose pending day plus these days is before today is late; blank: none. Not dated. */
  pendingSla: string;
  /** The current policy version: how many changes the policy settings (rounding, floor, cap, terms, late percent, clerk limit) have had. */
  policyVersion: string;
  /** The most OPEN or PENDING claims a person may hold: opening one more is refused; blank: none. Not dated. */
  maxOpen: string;
  /** The MID score threshold (whole number): a score at or above it shows MID while both thresholds are set; blank: unset. Not dated. */
  scoreMid: string;
  /** The HIGH score threshold (whole number): a score at or above it shows HIGH while both thresholds are set; blank: unset. Not dated. */
  scoreHigh: string;
  scoreLog: string;
  /** A claim whose due is above it (on the claim's date) cannot be opened with an empty note; blank: none. */
  noteThreshold: string;
  /** A claim whose due is above it (on the claim's date) goes to REVIEW when opened, until a steward reviews it; blank: none. */
  reviewThreshold: string;
  /** The rounding mode in force (half-up or half-even): a claim dated in its span rounds by it; blank: none, the policy date decides. */
  rounding: string;
  /** Entry date: while set, the default date of a new claim in place of the sheet's today; blank: off. Not dated. */
  entryDate: string;
  /** The pot, shared among the members of each balanced pool by share; blank: none. Not dated. */
  pot: string;
  /** The alert threshold: a person whose due-total crosses above it writes ALERT; blank: off. Not dated. */
  alertThreshold: string;
  /** The proof kinds, a comma separated list: a claim above the proof threshold needs a proof of
   *  each before it is settled or approved; blank: none. Not dated. */
  proofKinds: string;
  /** The default grade a quick-added person, or an imported line with a blank grade, takes; blank: A. Not dated. */
  defaultGrade: string;
  /** The parent sheet's id: a grade with no rate in force on a date uses the parent's; blank: none. Not dated. */
  parent: string;
  /** The month (1 to 12) the fiscal year starts in; 1 unless set. Not dated. */
  fiscalStartMonth: string };

/** The steward role delegated by a steward (delegator) to a user for from to to, inclusive, by the sheet's today. */
export type DelegationLine = { id: number; user: string; delegator: string; from: string; to: string };

/** A delegation's date as entered: blank (from: the sheet's today; to: the from-date) or yyyy-mm-dd. */
export const DELEGATION_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

export const ROLES = ['clerk', 'steward', 'viewer', 'restricted'] as const;

/** The actions in the permission matrix, with their standing rule (used while an entry is blank). */
export const PERM_ACTIONS = [
  ['open', 'clerk,steward'],
  ['settle', 'clerk,steward'],
  ['void', 'clerk,steward'],
  ['reassign', 'steward'],
  ['close', 'clerk,steward'],
  ['reopen', 'steward'],
  ['today', 'clerk,steward'],
] as const;

/** A permission entry as entered: blank (the standing rule), or a comma separated list of roles. */
export const PERM = /^\s*((clerk|steward)\s*(,\s*(clerk|steward)\s*)*)?$/;

/** The proof kinds as entered (trimmed): blank (none), or a comma separated list of receipt and photo. */
export const PROOF_KINDS = /^((receipt|photo)(,(receipt|photo))*)?$/;

/** A clerk limit as entered: blank, or 0.00 or more with up to two decimals. */
export const LIMIT = /^(\d{1,12}(\.\d{1,2})?)?$/;

/** A cap as entered: blank (no cap), or 0.00 or more with up to two decimals. */
export const CAP = /^(\d{1,12}(\.\d{1,2})?)?$/;

/** A floor as entered: 0.00 or more with up to two decimals. */
export const FLOOR = /^\d{1,12}(\.\d{1,2})?$/;

/** A late percent as entered: 0.00 or more with up to two decimals. */
export const LATE_PCT = /^\d{1,10}(\.\d{1,2})?$/;

/** A policy date as entered: blank (the sheet's today) or yyyy-mm-dd. */
export const POLICY_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

/** A period numbering from-date as entered: blank (off) or yyyy-mm-dd. */
export const NUMBERING_FROM = /^(\d{4}-\d{2}-\d{2})?$/;

/** A setting's from-date as entered: yyyy-mm-dd (blank, the sheet's today, is not checked here). */
export const FROM_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** An entry date as entered: blank (off) or yyyy-mm-dd. */
export const ENTRY_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

/** Grace days as entered: blank (off), or a whole number of days. */
export const GRACE_DAYS = /^(\d{1,4})?$/;
/** A rounding mode as entered: blank for none, else half-up or half-even. */
export const ROUNDING = /^(half-up|half-even)?$/;

/** A fiscal year start month as entered: a whole number from 1 to 12. */
export const FISCAL_START_MONTH = /^0?([1-9]|1[0-2])$/;

/** Terms as entered: a whole number of days. */
export const TERMS = /^\d{1,4}$/;

/** Query keys under sheetKey, so a re-load of the sheet re-reads them. */
export const rolesKey = (sheet: string) => [...sheetKey(sheet), 'roles'] as const;
export const delegationsKey = (sheet: string) => [...sheetKey(sheet), 'delegations'] as const;
export const settingsKey = (sheet: string) => [...sheetKey(sheet), 'settings'] as const;

export const sheetPath = (sheet: string) => `/api/sheets/${encodeURIComponent(sheet)}`;

export function useRoles(sheet: string) {
  return useQuery({
    queryKey: rolesKey(sheet),
    queryFn: () => getJson<RoleAssignment[]>(`${sheetPath(sheet)}/roles`),
  });
}

export function useSettings(sheet: string) {
  return useQuery({
    queryKey: settingsKey(sheet),
    queryFn: () => getJson<Settings>(`${sheetPath(sheet)}/settings`),
  });
}

export function useDelegations(sheet: string) {
  return useQuery({
    queryKey: delegationsKey(sheet),
    queryFn: () => getJson<DelegationLine[]>(`${sheetPath(sheet)}/delegations`),
  });
}

/** Query key for the role a user acts in on the sheet's today; under rolesKey, so a role change re-reads it. */
export const roleOfKey = (sheet: string, user: string) => [...rolesKey(sheet), 'of', user] as const;

/** The role the user acts in on the sheet's today (as of the screen's date, when one is set). */
export function useRoleOf(sheet: string, user: string) {
  return useQuery({
    queryKey: roleOfKey(sheet, user),
    queryFn: () => getJson<RoleAssignment>(`${sheetPath(sheet)}/role-of/${encodeURIComponent(user)}`),
  });
}
