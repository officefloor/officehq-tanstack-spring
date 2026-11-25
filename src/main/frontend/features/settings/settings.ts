import { useQuery } from '@tanstack/react-query';
import { asUser, getJson, postJson, putJson } from '../../api/http';
import { useCurrentUser } from '../session/session';
import { sheetKey, useSheetToday } from '../sheet/sheet';
import type { DatedCap, DatedCents, LateTerms } from '../claims/claims';
import { hundredths } from '../rates/rates';

/** The sheet's settings: the clerk limit with two decimals ("1.50"); null when there is no limit.
 *  The floor with two decimals: every live due is at least it. */
export type Settings = { clerkLimit: string | null; floor: string; terms: number; latePct: string;
  /** The rounding policy date (YYYY-MM-DD); null when blank: the sheet's today. */
  policyDate: string | null;
  /** Period numbering from (YYYY-MM-DD): claims opened on or after it are numbered within their
   *  period; null when blank (off). */
  periodNumberingFrom: string | null;
  /** The terms set per grade, by grade; a grade not in it uses the sheet's terms. */
  gradeTerms: Record<string, number>;
  /** The cap with two decimals: a person's due-total plus their cut total is at most it (the
   *  due-total not below 0.00); null when blank (no cap). */
  cap: string | null;
  /** The floors recorded, by from-date (earliest first); before the first, the starting floor. */
  floorFrom: DatedValue[];
  /** The late percents recorded, by from-date (earliest first); before the first, the starting one. */
  latePctFrom: DatedValue[];
  /** The proof threshold in force on the sheet's today, two decimals; null when blank (none). */
  proofThreshold: string | null;
  /** The note threshold in force on the sheet's today, two decimals; null when blank (none): a
   *  claim whose due is above the one in force on its date cannot be opened with an empty note. */
  noteThreshold: string | null;
  /** The review threshold in force on the sheet's today, two decimals; null when blank (none): a
   *  claim whose due is above the one in force on its date goes to REVIEW when opened. */
  reviewThreshold: string | null;
  /** The permission matrix: each action's entry as written, a comma separated list of roles; ""
   *  (blank) keeps the standing rule (see STANDING_ROLES). */
  perms: Record<string, string>;
  /** The grace days: a period is closed once the sheet's today passes its to-date plus these many
   *  days; null when blank (off). Not dated. */
  graceDays: number | null;
  /** The escalation gap: reminding a claim whose previous reminder was at least these many days
   *  before the sheet's today escalates it; null when blank (off). Not dated. */
  escalateAfter: number | null;
  /** The maximum of OPEN or PENDING claims per person: opening one more is refused; null when blank
   *  (none). Not dated. */
  maxOpen?: number | null;
  /** The review SLA: a REVIEW claim whose review day plus these many days is before the sheet's
   *  today is late; null when blank (none). Not dated. */
  reviewSla?: number | null;
  /** The pending SLA: a PENDING claim whose pending day plus these many days is before the sheet's
   *  today is late; null when blank (none). Not dated. */
  pendingSla?: number | null;
  /** The score thresholds: whole numbers; null when blank. While both are set each person shows a
   *  band (see scoreBand). Not dated. */
  scoreMid?: number | null;
  scoreHigh?: number | null;
  /** The score log switch: "on" or "" (blank: off). While on, changing the sheet's today writes a
   *  SCORE line per person before the SNAPSHOT lines. Not dated. */
  scoreLog?: string;
  /** The proof kinds: a comma separated list of receipt and photo; "" when none. While set, a claim
   *  above the proof threshold needs a proof of each before it is settled or approved. Not dated. */
  proofKinds?: string;
  /** The default grade: the grade a quick-added person, or an imported line with a blank grade, is
   *  given; "" when blank (A). Not dated. */
  defaultGrade?: string;
  /** The entry date (YYYY-MM-DD): while set, the default date of a new claim in place of the
   *  sheet's today; null when blank (off). Not dated. */
  entryDate: string | null;
  /** Each grade's grace days in force on the sheet's today; a grade with none then is left out. */
  gradeGrace: Record<string, number>;
  /** Each grade's grace days recorded, by from-date (earliest first; a null value: none from then). */
  gradeGraceFrom: Record<string, DatedValue[]>;
  /** Each grade's own proof threshold in force on the sheet's today, two decimals; a grade with
   *  none then is left out (a claim of that grade takes the sheet's). */
  gradeProofThreshold: Record<string, string>;
  /** Each grade's own clerk limit in force on the sheet's today, two decimals; a grade with none
   *  then is left out (a claim of that grade takes the sheet's). */
  gradeClerkLimit: Record<string, string>;
  /** The pot with two decimals: what each balanced pool splits among its members by share; null
   *  when blank (none). Not dated. */
  pot: string | null;
  /** The alert threshold with two decimals: a person whose due-total crosses above it is alerted;
   *  null when blank (off). Not dated. */
  alertThreshold: string | null;
  /** The parent sheet's id: a grade with no rate in force on a date here takes the parent's (then
   *  its parent's, up to three levels up); null when none. Not dated. */
  parent: string | null;
  /** The fiscal year start month, 1 to 12 (1 unless set). Not dated. */
  fiscalStartMonth: number;
  /** The rounding mode in force on the sheet's today ('half-up' or 'half-even'); null: none. */
  rounding: string | null;
  /** The rounding modes recorded, by from-date (earliest first; a null value: none from then). */
  roundingFrom: DatedValue[];
  /** The caps recorded, by from-date (earliest first; a null value: no cap from then). */
  capFrom?: DatedValue[];
  /** The current policy version (0: none made yet): every change of the rounding mode, floor, cap,
   *  terms, late percent or clerk limit is a new one. */
  policyVersion?: number;
  /** Each policy version's from-date, in the order made (null: none, it counts always). */
  policyFrom?: (string | null)[] };

/** The policy version in force on a date: how many versions have a from-date on or before it (a
 *  version with no from-date counts always). */
export function policyVersionOn(settings: Settings | undefined, date: string): number {
  return (settings?.policyFrom ?? []).filter((f) => f == null || f <= date).length;
}

/** The actions the permission matrix covers. */
export const PERM_ACTIONS = ['open', 'settle', 'void', 'reassign', 'close', 'reopen', 'today'] as const;
export type PermAction = (typeof PERM_ACTIONS)[number];

/** The roles an action is by when its entry in the permission matrix is blank. */
export const STANDING_ROLES: Record<PermAction, string> = {
  open: 'clerk,steward', settle: 'clerk,steward', void: 'clerk,steward', close: 'clerk,steward',
  reassign: 'steward', reopen: 'steward', today: 'clerk,steward,restricted',
};

/** Whether a role may take an action under the matrix (its entry, or the standing rule when blank). */
export function allows(perms: Record<string, string> | undefined, action: PermAction, role: string): boolean {
  const entry = (perms?.[action] ?? '').trim();
  return (entry === '' ? STANDING_ROLES[action] : entry).split(',').map((r) => r.trim()).includes(role);
}

/** An entry of the permission matrix: blank, or a comma separated list of clerk and steward. */
export const PERM_PATTERN = /^\s*$|^\s*(clerk|steward)\s*(,\s*(clerk|steward)\s*)*$/;

/** A setting's value recorded from a date (YYYY-MM-DD). */
export type DatedValue = { from: string; value: string | null };

/** The value in force on a date: the one with the latest from-date on or before it, else the start. */
export function valueOn(values: DatedValue[] | undefined, date: string, start: string): string {
  let best: DatedValue | undefined;
  for (const v of values ?? []) {
    if (v.from <= date && (best === undefined || v.from > best.from)) best = v;
  }
  return best?.value ?? start;
}

/** The body of a dated setting's save: its value, and its from-date (blank: the sheet's today). */
const dated = (value: unknown, from: string) => ({ value, from: from.trim() === '' ? null : from.trim() });

/** The terms a sheet starts with: a claim's due-by is its date plus this many days. */
export const DEFAULT_TERMS = 14;

/** The late percent a sheet starts with. */
export const DEFAULT_LATE_PCT = '0.00';

/** The floor a sheet starts with. */
export const DEFAULT_FLOOR = '1.00';

/** The role a user name has on the sheet. A name with no role set is a clerk. */
export type Role = { user: string; role: string };

export const ROLES = ['clerk', 'steward', 'viewer', 'restricted'] as const;

/** Under the sheet's key, so loading the sheet re-reads them. */
export const settingsKey = (sheetId: string) => [...sheetKey(sheetId), 'settings'] as const;
export const rolesKey = (sheetId: string) => [...sheetKey(sheetId), 'roles'] as const;
export const delegationsKey = (sheetId: string) => [...sheetKey(sheetId), 'delegations'] as const;

const base = (sheetId: string) => `/api/sheets/${encodeURIComponent(sheetId)}`;

export function setClerkLimit(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/clerk-limit`,
    dated(value.trim() === '' ? null : value.trim(), from), asUser(user));
}

export function setFloor(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/floor`, dated(value.trim(), from), asUser(user));
}

/** Sets the cap; blank clears it (no cap). */
export function setCap(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/cap`,
    dated(value.trim() === '' ? null : value.trim(), from), asUser(user));
}

/** Sets the proof threshold; blank clears it (none). */
export function setProofThreshold(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/proof-threshold`,
    dated(value.trim() === '' ? null : value.trim(), from), asUser(user));
}

/** Sets the review threshold; blank clears it (none). */
export function setReviewThreshold(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/review-threshold`,
    dated(value.trim() === '' ? null : value.trim(), from), asUser(user));
}

/** Sets the note threshold; blank clears it (none). */
export function setNoteThreshold(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/note-threshold`,
    dated(value.trim() === '' ? null : value.trim(), from), asUser(user));
}

export function setTerms(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/terms`, dated(Number(value.trim()), from), asUser(user));
}

/** Sets a grade's own terms in days. */
export function setGradeTerms(sheetId: string, grade: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/terms/${encodeURIComponent(grade)}`, dated(Number(value.trim()), from), asUser(user));
}

/** Sets a grade's grace days from a date; blank: none. */
export function setGradeGrace(sheetId: string, grade: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/grace/${encodeURIComponent(grade)}`,
    dated(value.trim() === '' ? null : Number(value.trim()), from), asUser(user));
}

/** Sets a grade's own clerk limit from a date; blank: none (the sheet's applies). */
export function setGradeClerkLimit(sheetId: string, grade: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/clerk-limit/${encodeURIComponent(grade)}`,
    dated(value.trim() === '' ? null : value.trim(), from), asUser(user));
}

export function setGradeProofThreshold(sheetId: string, grade: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/proof-threshold/${encodeURIComponent(grade)}`,
    dated(value.trim() === '' ? null : value.trim(), from), asUser(user));
}

export function setLatePct(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/late-pct`, dated(value.trim(), from), asUser(user));
}

/** Sets the rounding mode (half-up or half-even) from a date; blank: none. */
export function setRounding(sheetId: string, value: string, from: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/rounding`,
    dated(value.trim() === '' ? null : value.trim(), from), asUser(user));
}

/** Sets the rounding policy date; blank clears it (the sheet's today). */
export function setPolicyDate(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/policy-date`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

/** Sets the period-numbering-from date; blank turns period numbering off. */
export function setPeriodNumberingFrom(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/period-numbering-from`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

/** Sets the entry date (not dated); blank turns it off. */
export function setEntryDate(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/entry-date`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

/** Sets the grace days (not dated); blank turns them off. */
export function setGraceDays(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/grace-days`,
    { value: value.trim() === '' ? null : Number(value.trim()) }, asUser(user));
}

/** Sets the escalation gap in days (not dated); blank turns it off. */
export function setEscalateAfter(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/escalate-after`,
    { value: value.trim() === '' ? null : Number(value.trim()) }, asUser(user));
}

/** Sets the maximum of open claims per person (not dated); blank sets none. */
export function setMaxOpen(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/max-open`,
    { value: value.trim() === '' ? null : Number(value.trim()) }, asUser(user));
}

/** Sets a score threshold (score-mid or score-high; not dated); blank: none. */
export function setScoreThreshold(sheetId: string, key: 'score-mid' | 'score-high', value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/${key}`,
    { value: value.trim() === '' ? null : Number(value.trim()) }, asUser(user));
}

/** A person's band from their score: HIGH at or above the high threshold, MID at or above the mid
 *  one, else LOW; '' while either threshold is blank. */
export function scoreBand(score: bigint, settings: Settings | undefined): string {
  const mid = settings?.scoreMid;
  const high = settings?.scoreHigh;
  if (mid == null || high == null) return '';
  if (score >= BigInt(high)) return 'HIGH';
  if (score >= BigInt(mid)) return 'MID';
  return 'LOW';
}

/** Sets the review SLA in days (not dated); blank: none. */
export function setReviewSla(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/review-sla`,
    { value: value.trim() === '' ? null : Number(value.trim()) }, asUser(user));
}

/** Sets the pending SLA in days (not dated); blank: none. */
export function setPendingSla(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/pending-sla`,
    { value: value.trim() === '' ? null : Number(value.trim()) }, asUser(user));
}

/** Sets the pot (not dated); blank: none. */
export function setPot(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/pot`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

/** Sets the alert threshold (not dated); blank: off. */
export function setAlertThreshold(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/alert-threshold`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

/** Sets the fiscal year start month (not dated): a whole number 1 to 12. */
export function setFiscalStartMonth(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/fiscal-start-month`, { value: Number(value.trim()) }, asUser(user));
}

/** Sets the parent sheet (not dated); blank: none. */
export function setParent(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/parent`,
    { value: value.trim() === '' ? null : value.trim() }, asUser(user));
}

/** Sets the proof kinds (not dated): a comma separated list of receipt and photo; blank: none. */
export function setProofKinds(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/proof-kinds`, { value: value.trim() }, asUser(user));
}

/** Sets the default grade (not dated): one of the grades; blank: A. */
/** Sets the score log switch (not dated): "on" or blank (off). */
export function setScoreLog(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/score-log`, { value: value.trim() }, asUser(user));
}

export function setDefaultGrade(sheetId: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/default-grade`, { value: value.trim() }, asUser(user));
}

/** Sets an action's entry in the permission matrix (not dated); blank keeps the standing rule. */
export function setPermission(sheetId: string, action: string, value: string, user: string): Promise<Settings> {
  return putJson<Settings>(`${base(sheetId)}/settings/perm/${encodeURIComponent(action)}`, { value: value.trim() }, asUser(user));
}

export function setRole(sheetId: string, name: string, role: string, user: string): Promise<Role> {
  return putJson<Role>(`${base(sheetId)}/roles/${encodeURIComponent(name.trim())}`, { role: role.trim() }, asUser(user));
}

export function useSettings(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: settingsKey(sheetId),
    queryFn: () => getJson<Settings>(`${base(sheetId)}/settings`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** One policy version: its number, from-date (null: from the start), the setting it changed and its
 *  value (null: blank), and how many of the sheet's claims are under it (the version in force on their date). */
export type PolicyVersion = { version: number; from: string | null; key: string; value: string | null; claims: number };

export const policyKey = (sheetId: string) => [...settingsKey(sheetId), 'policy'] as const;

/** The policy versions, oldest first; read only once shown (and re-read each time it is shown). */
export function usePolicyVersions(sheetId: string, enabled: boolean) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: policyKey(sheetId),
    queryFn: () => getJson<PolicyVersion[]>(`${base(sheetId)}/policy`, asUser(user)),
    enabled: enabled && sheetId !== '' && user !== '',
  });
}

export function useRoles(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: rolesKey(sheetId),
    queryFn: () => getJson<Role[]>(`${base(sheetId)}/roles`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** The sheet's floor in cents in force on a date (the starting floor until the settings are read). */
export function useFloorCents(sheetId: string): DatedCents {
  return floorCents(useSettings(sheetId).data);
}

/** The floor in cents in force on a date, from a sheet's settings (the starting floor while unread). */
export function floorCents(settings: Settings | undefined): DatedCents {
  const floors = settings?.floorFrom;
  return (date) => hundredths(valueOn(floors, date, DEFAULT_FLOOR));
}

/** The sheet's cap in cents in force on a date (undefined: none then). */
export function useCapCents(sheetId: string): DatedCap {
  return capCents(useSettings(sheetId).data, useSheetToday());
}

/** The cap in cents in force on a date from a sheet's settings (undefined: none then), with that
 *  sheet's today. */
export function capCents(settings: Settings | undefined, today: string): DatedCap {
  return {
    today,
    on: (date) => {
      if (settings?.capFrom === undefined) {
        const cap = settings?.cap;
        return cap == null ? undefined : hundredths(cap);
      }
      let best: DatedValue | undefined;
      for (const v of settings.capFrom) {
        if (v.from <= date && (best === undefined || v.from > best.from)) best = v;
      }
      return best?.value == null ? undefined : hundredths(best.value);
    },
  };
}

/** What an OPEN claim's late charge depends on: the sheet's today and the late percent in force on
 *  a date in hundredths (the starting values until the settings are read); and the rounding policy date
 *  in force (blank: the sheet's today); and each grade's grace days in force on a date. */
export function useLateTerms(sheetId: string): LateTerms {
  return lateTerms(useSettings(sheetId).data, useSheetToday());
}

/** The late terms from a sheet's settings and that sheet's today (see useLateTerms). */
export function lateTerms(settings: Settings | undefined, today: string): LateTerms {
  return {
    today,
    pct: (date) => hundredths(valueOn(settings?.latePctFrom, date, DEFAULT_LATE_PCT)),
    policyDate: settings?.policyDate ?? today,
    rounding: (date) => valueOn(settings?.roundingFrom, date, ''),
    grace: (grade, date) => {
      const v = valueOn(settings?.gradeGraceFrom?.[grade], date, '');
      return v === '' ? 0 : Number(v);
    },
  };
}

/** The role a user name has: clerk unless set otherwise. */
export function roleOf(roles: Role[] | undefined, name: string): string {
  return roles?.find((r) => r.user === name)?.role ?? 'clerk';
}

/** A steward's delegation of the steward role to a user, from a date to a date (YYYY-MM-DD, both
 *  inclusive, by the sheet's today). */
export type Delegation = { steward: string; user: string; from: string; to: string };

/** The fields of the delegate form; a blank from-date is the sheet's today. */
export type DelegateInput = { user: string; from: string; to: string };

export function delegate(sheetId: string, f: DelegateInput, user: string): Promise<Delegation> {
  const blank = (v: string) => (v.trim() === '' ? null : v.trim());
  return postJson<Delegation>(`${base(sheetId)}/delegations`,
    { user: f.user.trim(), from: blank(f.from), to: blank(f.to) }, asUser(user));
}

export function useDelegations(sheetId: string) {
  const [user] = useCurrentUser();
  return useQuery({
    queryKey: delegationsKey(sheetId),
    queryFn: () => getJson<Delegation[]>(`${base(sheetId)}/delegations`, asUser(user)),
    enabled: sheetId !== '' && user !== '',
  });
}

/** The role a user name acts in: steward while a delegation to them covers the sheet's today,
 *  else the role set for them (clerk unless set otherwise). */
export function useActingRole(sheetId: string, name: string): string {
  const roles = useRoles(sheetId).data;
  const delegations = useDelegations(sheetId).data;
  const today = useSheetToday();
  const delegated = (delegations ?? []).some((d) => d.user === name && d.from <= today && today <= d.to);
  return delegated ? 'steward' : roleOf(roles, name);
}
