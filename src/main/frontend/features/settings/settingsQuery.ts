import { useQuery } from '@tanstack/react-query';
import { getJson, putJson } from '../../api/http';
import { sheetKey, useSheetToday } from '../sheet/sheetQuery';
import { useMemo } from 'react';
import { useClaims } from '../claims/claimsQuery';
import { numberKey } from '../claims/overdue';
import { usePeople } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import type { Claim } from '../claims/claimsQuery';
import { toCents } from '../claims/claimsQuery';
import { usePools } from '../pools/poolsQuery';
import type { Pool } from '../pools/poolsQuery';
import type { DatedValue, Late } from '../claims/overdue';

/** A role a user name holds on the sheet; any name without one is a clerk. */
export type RoleRow = { user: string; role: string };

/** The sheet's settings: the clerk limit (two decimals), or null for no limit; the floor (two
 *  decimals) a claim's live due is raised to; the terms (days) a claim is due by after its date; the
 *  late percent (two decimals) an overdue claim is charged per full 30 days; the policy date
 *  (yyyy-MM-dd) a claim dated before rounds half up (else half to even), null when blank (the
 *  sheet's today); the period numbering from-date (yyyy-MM-dd), null when blank (off); the cap (two
 *  decimals) a person's due-total is held to, null when blank (none); the proof threshold (two
 *  decimals) above which a claim's due needs a proof to be settled or approved, null when blank (none); the note threshold
 *  (two decimals) above which a claim's due needs a note to be opened, null when blank (none); the entry date
 *  (yyyy-MM-dd) a new claim with no date takes in place of the sheet's today, null when blank (off). Each is the value in force on
 *  the sheet's today; `dated` is every value recorded for a dated setting, by key, each from its
 *  from-date, ordered by from-date. `gradeGrace` is, by grade, the grace days in force (null: none). `gradeProofThreshold` is, by grade, the grade's own proof threshold in force (two decimals; null: none — the sheet's applies). `permissions` is, by action, the roles that may take it ('' for the standing rule). `pot` (two decimals) is shared out among each balanced pool's members, null when blank (none); not dated. `parent` is the id of the sheet whose rates this one falls back to, null when none; not dated. `rounding` is the rounding mode in force (half-up or half-even), null when none (rounding goes by the policy date); dated. */
export type Settings = { clerkLimit: string | null; floor: string; terms: number; latePct: string; policyDate: string | null; periodNumberingFrom: string | null; gradeTerms: Record<string, number>; cap: string | null; proofThreshold: string | null; dated?: Record<string, DatedValue[]>; permissions?: Partial<Record<PermAction, string>>; graceDays?: number | null; escalateAfter?: number | null; reviewSla?: number | null; pendingSla?: number | null; noteThreshold?: string | null; reviewThreshold?: string | null; entryDate?: string | null; gradeGrace?: Partial<Record<string, number | null>>; gradeProofThreshold?: Partial<Record<string, string | null>>; pot?: string | null; parent?: string | null; fiscalStartMonth?: number; alertThreshold?: string | null; rounding?: string | null; proofKinds?: string | null; defaultGrade?: string | null; gradeClerkLimit?: Partial<Record<string, string | null>>; scoreMid?: number | null; scoreHigh?: number | null; scoreLog?: string | null; maxOpen?: number | null;
  /** The current policy version (0: none made), and each version: its number, the setting changed, its from-date (null: counts always) and the value it set. */
  policyVersion?: number; policyVersions?: PolicyVersion[] };

/** A policy version: one change to a policy setting (rounding, floor, cap, terms, late-pct, clerk-limit). */
export type PolicyVersion = { number: number; key: string; from: string | null; value: string | null };

/** The policy version in force on a date: how many versions have no from-date or one on or before it. */
export function policyVersionOn(versions: PolicyVersion[], date: string): number {
  return versions.filter((v) => v.from === null || v.from <= date).length;
}

/** The actions the permission matrix covers: each takes a comma separated list of roles that may do
 *  it; a blank entry keeps the standing rule (open, settle, void and close by clerk and steward;
 *  reassign and reopen by steward; today by anyone but a viewer). Not dated. */
export const PERM_ACTIONS = ['open', 'settle', 'void', 'reassign', 'close', 'reopen', 'today'] as const;
export type PermAction = (typeof PERM_ACTIONS)[number];

/** The standing rule of each action, shown beside a blank entry. */
export const PERM_STANDING: Record<PermAction, string> = {
  open: 'clerk,steward',
  settle: 'clerk,steward',
  void: 'clerk,steward',
  reassign: 'steward',
  close: 'clerk,steward',
  reopen: 'steward',
  today: 'clerk,steward',
};

/** A permission entry as the form takes it: roles (clerk, steward) separated by commas, or blank. */
export const PERM_ROLES = /^\s*(clerk|steward)\s*(,\s*(clerk|steward)\s*)*$/;

/** The settings that are dated, by key: each is saved from a from-date (blank: the sheet's today). */
export const DATED_KEYS = ['clerk-limit', 'floor', 'terms', 'terms-A', 'terms-B', 'terms-C', 'late-pct', 'cap', 'proof-threshold', 'note-threshold', 'review-threshold', 'grace-A', 'grace-B', 'grace-C', 'proof-threshold-A', 'proof-threshold-B', 'proof-threshold-C', 'rounding', 'clerk-limit-A', 'clerk-limit-B', 'clerk-limit-C'] as const;
export type DatedKey = (typeof DATED_KEYS)[number];

/** The grades terms can be set for. */
export const GRADES = ['A', 'B', 'C'] as const;
export type Grade = (typeof GRADES)[number];

/** The roles a user name can be given: a viewer sees everything and can change nothing; a restricted
 *  user sees on the people list only their own person and the people of the crews it leads or belongs to. */
export const ROLES = ['clerk', 'steward', 'viewer', 'restricted'] as const;

/** The roles a permission entry can name. */
export const PERM_ROLE_NAMES = ['clerk', 'steward'] as const;

// Kept under the sheet's key, so (re-)loading a sheet drops them and re-reads them from the store.
export const rolesKey = (sheetId: string) => [...sheetKey(sheetId), 'roles'] as const;
export const settingsKey = (sheetId: string) => [...sheetKey(sheetId), 'settings'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

export function useRoles(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<RoleRow[]>(`${base(sheetId)}/roles`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

export function setRole(sheetId: string, name: string, role: string, user: string) {
  return putJson<RoleRow>(`${base(sheetId)}/roles/${encodeURIComponent(name)}`, { role }, user);
}

export function useSettings(sheetId: string, user: string, enabled = true) {
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<Settings>(`${base(sheetId)}/settings`, user),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

/** The settings the form changed: an absent key is left as it is; a blank clerk limit means no
 *  limit; a blank policy date means the sheet's today. `from` gives, by key, the date a dated
 *  setting saved is recorded from (absent: the sheet's today). */
export type SettingsChange = { clerkLimit?: string; floor?: string; terms?: string; gradeTerms?: Partial<Record<Grade, string>>; latePct?: string; policyDate?: string; periodNumberingFrom?: string; cap?: string; proofThreshold?: string; graceDays?: string; escalateAfter?: string; reviewSla?: string; pendingSla?: string; noteThreshold?: string; reviewThreshold?: string; entryDate?: string; gradeGrace?: Partial<Record<Grade, string>>; gradeProofThreshold?: Partial<Record<Grade, string>>; gradeClerkLimit?: Partial<Record<Grade, string>>; permissions?: Partial<Record<PermAction, string>>; pot?: string; parent?: string; fiscalStartMonth?: string; alertThreshold?: string; rounding?: string; proofKinds?: string; defaultGrade?: string; scoreMid?: string; scoreHigh?: string; scoreLog?: string; maxOpen?: string; from?: Partial<Record<DatedKey, string>> };

/** Save the settings the form changed. */
export function saveSettings(sheetId: string, change: SettingsChange, user: string) {
  return putJson<Settings>(
    `${base(sheetId)}/settings`,
    {
      clerkLimit: change.clerkLimit ? change.clerkLimit : null,
      keepClerkLimit: change.clerkLimit === undefined,
      floor: change.floor === undefined ? null : change.floor,
      terms: change.terms === undefined ? null : Number(change.terms),
      gradeTerms: Object.fromEntries(Object.entries(change.gradeTerms ?? {}).map(([g, t]) => [g, Number(t)])),
      latePct: change.latePct === undefined ? null : change.latePct,
      policyDate: change.policyDate ? change.policyDate : null,
      changePolicyDate: change.policyDate !== undefined,
      periodNumberingFrom: change.periodNumberingFrom ? change.periodNumberingFrom : null,
      changePeriodNumberingFrom: change.periodNumberingFrom !== undefined,
      cap: change.cap ? change.cap : null,
      changeCap: change.cap !== undefined,
      proofThreshold: change.proofThreshold ? change.proofThreshold : null,
      changeProofThreshold: change.proofThreshold !== undefined,
      graceDays: change.graceDays ? Number(change.graceDays) : null,
      changeGraceDays: change.graceDays !== undefined,
      escalateAfter: change.escalateAfter ? Number(change.escalateAfter) : null,
      changeEscalateAfter: change.escalateAfter !== undefined,
      reviewSla: change.reviewSla ? Number(change.reviewSla) : null,
      changeReviewSla: change.reviewSla !== undefined,
      pendingSla: change.pendingSla ? Number(change.pendingSla) : null,
      changePendingSla: change.pendingSla !== undefined,
      maxOpen: change.maxOpen ? Number(change.maxOpen) : null,
      changeMaxOpen: change.maxOpen !== undefined,
      scoreMid: change.scoreMid ? Number(change.scoreMid) : null,
      changeScoreMid: change.scoreMid !== undefined,
      scoreHigh: change.scoreHigh ? Number(change.scoreHigh) : null,
      changeScoreHigh: change.scoreHigh !== undefined,
      scoreLog: change.scoreLog ? change.scoreLog : null,
      changeScoreLog: change.scoreLog !== undefined,
      noteThreshold: change.noteThreshold ? change.noteThreshold : null,
      changeNoteThreshold: change.noteThreshold !== undefined,
      reviewThreshold: change.reviewThreshold ? change.reviewThreshold : null,
      changeReviewThreshold: change.reviewThreshold !== undefined,
      entryDate: change.entryDate ? change.entryDate : null,
      changeEntryDate: change.entryDate !== undefined,
      // a blank grace is none (null); a grade not given is left as it is
      gradeGrace: Object.fromEntries(Object.entries(change.gradeGrace ?? {}).map(([g, d]) => [g, d ? Number(d) : null])),
      // a blank grade proof threshold is none (null): the sheet's applies; a grade not given is left as it is
      gradeProofThreshold: Object.fromEntries(Object.entries(change.gradeProofThreshold ?? {}).map(([g, t]) => [g, t ? t : null])),
      // a blank grade clerk limit is none (null): the sheet's applies; a grade not given is left as it is
      gradeClerkLimit: Object.fromEntries(Object.entries(change.gradeClerkLimit ?? {}).map(([g, l]) => [g, l ? l : null])),
      pot: change.pot ? change.pot : null,
      changePot: change.pot !== undefined,
      parent: change.parent ? change.parent : null,
      changeParent: change.parent !== undefined,
      fiscalStartMonth: change.fiscalStartMonth === undefined ? null : Number(change.fiscalStartMonth),
      changeFiscalStartMonth: change.fiscalStartMonth !== undefined,
      alertThreshold: change.alertThreshold ? change.alertThreshold : null,
      changeAlertThreshold: change.alertThreshold !== undefined,
      rounding: change.rounding ? change.rounding : null,
      changeRounding: change.rounding !== undefined,
      proofKinds: change.proofKinds ? change.proofKinds : null,
      changeProofKinds: change.proofKinds !== undefined,
      // a blank default grade is none (null): a new person takes grade A
      defaultGrade: change.defaultGrade ? change.defaultGrade : null,
      changeDefaultGrade: change.defaultGrade !== undefined,
      from: change.from ?? {},
      permissions: change.permissions ?? {},
    },
    user,
  );
}

/** The sheet's floor, once its settings are loaded. */
export function useFloor(sheetId: string, user: string, enabled = true): string | undefined {
  return useSettings(sheetId, user, enabled).data?.floor;
}

/** The sheet's review SLA (days; null for none), once its settings are loaded. */
export function useReviewSla(sheetId: string, user: string, enabled = true): number | null | undefined {
  const data = useSettings(sheetId, user, enabled).data;
  return data ? (data.reviewSla ?? null) : undefined;
}

/** The sheet's pending SLA (days; null for none), once its settings are loaded. */
export function usePendingSla(sheetId: string, user: string, enabled = true): number | null | undefined {
  const data = useSettings(sheetId, user, enabled).data;
  return data ? (data.pendingSla ?? null) : undefined;
}

/** The sheet's score thresholds (null for blank), once its settings are loaded. */
export function useScoreThresholds(sheetId: string, user: string, enabled = true): { mid: number | null; high: number | null } | undefined {
  const data = useSettings(sheetId, user, enabled).data;
  return data ? { mid: data.scoreMid ?? null, high: data.scoreHigh ?? null } : undefined;
}

/** The sheet's terms (days), once its settings are loaded. */
export function useTerms(sheetId: string, user: string, enabled = true): number | undefined {
  return useSettings(sheetId, user, enabled).data?.terms;
}

/** What a claim's late charge, floor and rounding depend on (the sheet's today, terms, late percent
 *  and floor by date, policy date, the dates of its numbered claims, and each grade's grace days by
 *  date with the people whose grade decides them), once loaded. */
export function useLate(sheetId: string, user: string, enabled = true): Late | undefined {
  const settings = useSettings(sheetId, user, enabled).data;
  const today = useSheetToday(sheetId, user);
  const claims = useClaims(sheetId, user, enabled).data;
  const people = usePeople(sheetId, user, enabled).data;
  const pools = usePools(sheetId, user, enabled).data;
  return useMemo(() => lateOf(settings, today, claims, people, pools), [settings, today, claims, people, pools]);
}

/** What a claim's late charge depends on, worked out from the sheet's loaded data (see useLate). */
export function lateOf(
  settings: Settings | undefined,
  today: string,
  claims: Claim[] | undefined,
  people: Person[] | undefined,
  pools?: Pool[] | undefined,
): Late | undefined {
  if (!settings || !today || !claims || !people) return undefined;
  if ((settings.cap || settings.dated?.cap?.some((d) => d.value !== null)) && !pools) return undefined; // the cap covers each person's cut total too
  const cuts = new Map<number, number>();
  for (const p of pools ?? []) for (const m of p.members) {
    if (m.personId != null && m.cut != null) cuts.set(m.personId, (cuts.get(m.personId) ?? 0) + toCents(m.cut));
  }
  const persons = new Map(people.map((p) => [p.id, p]));
  const dates = new Map<string, string>();
  for (const c of claims) if (c.number !== null) dates.set(numberKey(c.personId, c.number), c.date);
  const graces = Object.fromEntries(GRADES.map((g) => [g, settings.dated?.[`grace-${g}`] ?? []]));
  return { today, terms: settings.terms, latePct: settings.latePct, policyDate: settings.policyDate ?? today, dates, cap: settings.cap, caps: settings.dated?.cap, floors: settings.dated?.floor, latePcts: settings.dated?.['late-pct'], roundings: settings.dated?.rounding, graces, persons, cuts };
}

/** A rounding mode as the form takes it: half-up or half-even, or blank for none. */
export const ROUNDING = /^(half-up|half-even)$/;

/** A policy date as the form takes it: yyyy-MM-dd, or blank for the sheet's today. */
export const POLICY_DATE = /^\d{4}-\d{2}-\d{2}$/;

/** A clerk limit as the form takes it: 0.00 or more, with up to two decimals. */
export const LIMIT = /^\d{1,13}(\.\d{1,2})?$/;

/** A cap as the form takes it: 0.00 or more, with up to two decimals, or blank for none. */
export const CAP = LIMIT;

/** A proof threshold as the form takes it: 0.00 or more, with up to two decimals, or blank for none. */
export const PROOF_THRESHOLD = LIMIT;

/** Proof kinds as the form takes them: a comma separated list of receipt and photo, or blank for none. */
export const DEFAULT_GRADE = /^[ABC]$/;
export const PROOF_KINDS = /^\s*(receipt|photo)\s*(,\s*(receipt|photo)\s*)*$/;

/** A note threshold as the form takes it: 0.00 or more, with up to two decimals, or blank for none. */
export const NOTE_THRESHOLD = LIMIT;

/** A parent sheet id as the form takes it: a sheet id, or blank for none. */
export const PARENT = /^[A-Za-z0-9._-]{1,100}$/;

/** A pot as the form takes it: 0.00 or more, with up to two decimals, or blank for none. */
export const POT = LIMIT;

/** An alert threshold as the form takes it: 0.00 or more, with up to two decimals, or blank for off. */
export const ALERT_THRESHOLD = LIMIT;

/** A fiscal year start month as the form takes it: a month, 1 to 12. */
export const FISCAL_START_MONTH = /^(0?[1-9]|1[0-2])$/;

/** The month (1 to 12) the sheet's fiscal year starts in, once its settings are loaded; 1 unless set. */
export function useFiscalStartMonth(sheetId: string, user: string, enabled = true): number | undefined {
  const settings = useSettings(sheetId, user, enabled).data;
  return settings ? (settings.fiscalStartMonth ?? 1) : undefined;
}

/** The fiscal year (FY<yyyy>, by the calendar year its first day falls in) a date (yyyy-MM-dd) falls in. */
export function fiscalYearOf(date: string, startMonth: number): string {
  const year = Number(date.slice(0, 4));
  const month = Number(date.slice(5, 7));
  return `FY${month >= startMonth ? year : year - 1}`;
}

/** A floor as the form takes it: 0.00 or more, with up to two decimals. */
export const FLOOR = LIMIT;

/** Grace days as the form takes them: a whole number of days, 0 or more, or blank for off. */
export const GRACE_DAYS = /^\d{1,5}$/;
/** A score threshold: a whole number (may be negative). */
export const SCORE_THRESHOLD = /^-?\d{1,9}$/;

/** Terms as the form takes them: a whole number of days, 0 or more. */
export const TERMS = /^\d{1,5}$/;

/** A late percent as the form takes it: 0.00 or more, with up to two decimals. */
export const LATE_PCT = /^\d{1,5}(\.\d{1,2})?$/;
