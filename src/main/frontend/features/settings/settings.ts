import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { liveKey, useLiveReads } from '../../api/liveReads';
import type { Late, OnDate } from '../rates/rates';
import type { Grade } from '../people/people';
import { useSheetToday } from '../sheet/today';

/** A dated setting's value (null: blank) recorded from a date (YYYY-MM-DD). */
export type DatedValue = { from: string; value: string | null };

/** The sheet's settings by key — a dated setting's value in force on the sheet's today; a blank setting is null (a blank
 *  clerk limit: no limit) — and every value recorded for each dated setting, oldest from-date first. */
export type Settings = { values: Record<string, string | null>; dated?: Record<string, DatedValue[]>; policy?: PolicyVersion[] };

/** A version of the sheet's policy (the rounding mode, the floor, the cap, the terms, the late percent and the clerk
 *  limit, versioned together): its number, from 1 in the order made, and its from-date (null: none, it counts always). */
export type PolicyVersion = { number: number; from: string | null; key: string; value: string | null };

/** The sheet's current policy version number (0: none made). */
export function usePolicyVersion(sheet: string): number | undefined {
  const policy = useSettings(sheet).data?.policy;
  return policy === undefined ? undefined : policy.reduce((m, v) => Math.max(m, v.number), 0);
}

/** The policy version in force on a date: the number of versions whose from-date is on or before it (a version with
 *  no from-date counts always). */
export function usePolicyOn(sheet: string): ((date: string) => number) | undefined {
  const policy = useSettings(sheet).data?.policy;
  if (policy === undefined) return undefined;
  return (date: string) => policy.filter((v) => v.from === null || v.from <= date).length;
}

/** The sheet's policy versions, oldest first (undefined while loading). */
export function usePolicyVersions(sheet: string): PolicyVersion[] | undefined {
  const policy = useSettings(sheet).data?.policy;
  return policy === undefined ? undefined : [...policy].sort((a, b) => a.number - b.number);
}

/** The settings that carry a figure, and so are saved from a from-date. */
export const DATED_KEYS = ['clerk-limit', 'cap', 'proof-threshold', 'note-threshold', 'review-threshold', 'floor', 'terms', 'terms-A', 'terms-B', 'terms-C', 'grace-A', 'grace-B', 'grace-C', 'proof-threshold-A', 'proof-threshold-B', 'proof-threshold-C', 'clerk-limit-A', 'clerk-limit-B', 'clerk-limit-C', 'late-pct', 'rounding'] as const;

/** A dated setting's value in force on a date: the one recorded with the latest from-date on or before it; before every
 *  from-date (or when blank) `start`, the sheet's starting value. */
export function valueOn(settings: Settings | undefined, key: string, date: string, start: string): string {
  let best: DatedValue | undefined;
  for (const d of settings?.dated?.[key] ?? []) {
    if (d.from <= date && (best === undefined || best.from < d.from)) best = d;
  }
  return best?.value || start;
}

/** A role the sheet gives a user name; a name with none is a clerk. */
export type RoleRow = { user: string; role: string };

/** The permission matrix: for each action, the roles that may take it (blank: the standing rule). */
export const PERM_KEYS = ['perm-open', 'perm-settle', 'perm-void', 'perm-reassign', 'perm-close', 'perm-reopen', 'perm-today'] as const;

export const SETTING_KEYS = ['clerk-limit', 'pot', 'cap', 'alert-threshold', 'proof-threshold', 'note-threshold', 'review-threshold', 'floor', 'terms', 'terms-A', 'terms-B', 'terms-C', 'grace-A', 'grace-B', 'grace-C', 'proof-threshold-A', 'proof-threshold-B', 'proof-threshold-C', 'clerk-limit-A', 'clerk-limit-B', 'clerk-limit-C', 'late-pct', 'rounding', 'policy-date', 'period-numbering-from', 'grace-days', 'escalate-after', 'max-open', 'review-sla', 'pending-sla', 'score-mid', 'score-high', 'score-log', 'entry-date', 'fiscal-start-month', 'parent', 'proof-kinds', 'default-grade', ...PERM_KEYS] as const;

/** The proof kinds the form accepts: blank (none) or a comma separated list of proof kinds. */
export const PROOF_KINDS = /^(\s*(receipt|photo)\s*(,\s*(receipt|photo)\s*)*)?$/;

/** A permission the form accepts: blank (the standing rule) or a comma separated list of roles. */
export const PERM = /^(\s*(clerk|steward)\s*(,\s*(clerk|steward)\s*)*)?$/;

/** The floor a sheet starts with. */
export const DEFAULT_FLOOR = '1.00';

/** The terms a sheet starts with: a claim is due by its date plus this many days. */
export const DEFAULT_TERMS = '14';
/** The late percent a sheet starts with. */
export const DEFAULT_LATE_PCT = '0.00';

export const ROLES = ['clerk', 'steward', 'viewer', 'restricted'] as const;

/** Under ['sheet', id], so loading the sheet re-reads them from the store. */
export const settingsKey = (sheet: string) => ['sheet', sheet, 'settings'] as const;
export const rolesKey = (sheet: string) => ['sheet', sheet, 'roles'] as const;
export const delegationsKey = (sheet: string) => ['sheet', sheet, 'delegations'] as const;

/** A steward's role delegated to a user name, by the steward, from a date to a date (inclusive, by the sheet's today). */
export type DelegationRow = { id: number; user: string; by: string; from: string; to: string };

export function useDelegations(sheet: string) {
  return useQuery({
    queryKey: delegationsKey(sheet),
    queryFn: () => getJson<DelegationRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/delegations`),
  });
}

/** A delegation date the form accepts: blank (the sheet's today) or a date YYYY-MM-DD. */
export const DELEGATE_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

export function useSettings(sheet: string) {
  const live = useLiveReads();
  return useQuery({
    queryKey: liveKey(settingsKey(sheet), live),
    queryFn: () => getJson<Settings>(`/api/sheets/${encodeURIComponent(sheet)}/settings`, live),
  });
}

export function useRoles(sheet: string) {
  return useQuery({
    queryKey: rolesKey(sheet),
    queryFn: () => getJson<RoleRow[]>(`/api/sheets/${encodeURIComponent(sheet)}/roles`),
  });
}

export const myRoleKey = (sheet: string) => ['sheet', sheet, 'my-role'] as const;

/** The signed-in user's role on the sheet (a steward while a delegation covers its today); as of the screen's as-of
 *  date, the role they had then. */
export function useMyRole(sheet: string) {
  const live = useLiveReads();
  return useQuery({
    queryKey: liveKey(myRoleKey(sheet), live),
    queryFn: () => getJson<{ role: string }>(`/api/sheets/${encodeURIComponent(sheet)}/my-role`, live),
  });
}

/** A clerk limit the form accepts: blank (no limit) or an amount with up to two decimals. */
export const LIMIT = /^(\d{1,10}(\.\d{1,2})?)?$/;

/** A pot the form accepts: blank (none) or an amount with up to two decimals. */
export const POT = LIMIT;

/** A cap the form accepts: blank (no cap) or an amount with up to two decimals. */
export const CAP = LIMIT;

/** An alert threshold the form accepts: blank (off) or an amount with up to two decimals. */
export const ALERT_THRESHOLD = LIMIT;

/** A proof threshold the form accepts: blank (none) or an amount with up to two decimals. */
export const PROOF_THRESHOLD = LIMIT;

/** A note threshold the form accepts: blank (none) or an amount with up to two decimals. */
export const NOTE_THRESHOLD = LIMIT;

/** A review threshold the form accepts: blank (none) or an amount with up to two decimals. */
export const REVIEW_THRESHOLD = LIMIT;

/** The sheet's cap in force on a date: the most a person's due-total comes to (two decimals); undefined when blank or
 *  never set by then (no cap). */
export function useCap(sheet: string): (date: string) => string | undefined {
  const settings = useSettings(sheet).data;
  return (date: string) => valueOn(settings, 'cap', date, '') || undefined;
}

/** A floor the form accepts: an amount with up to two decimals. */
export const FLOOR = /^\d{1,10}(\.\d{1,2})?$/;

/** The sheet's floor in force on a date (a claim's date): the least live due a claim has, as shown (two decimals). */
export function useFloor(sheet: string): OnDate {
  const settings = useSettings(sheet).data;
  return (date: string) => valueOn(settings, 'floor', date, DEFAULT_FLOOR);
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

/** A rounding mode the form accepts: blank (none: the policy date decides), half-up or half-even. */
export const ROUNDING = /^(half-up|half-even)?$/;

/** A policy date the form accepts: blank (the sheet's today) or a date YYYY-MM-DD. */
export const POLICY_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

/** A period-numbering-from date the form accepts: blank (off) or a date YYYY-MM-DD. */
export const PERIOD_NUMBERING_FROM = /^(\d{4}-\d{2}-\d{2})?$/;

/** An entry date the form accepts: blank (off: new claims default to the sheet's today) or a date YYYY-MM-DD. */
export const ENTRY_DATE = /^(\d{4}-\d{2}-\d{2})?$/;

/** A parent sheet the form accepts: blank (none) or a sheet id. */
export const PARENT = /^([A-Za-z0-9._-]{1,200})?$/;

/** The sheet's parent sheet id, whose rates it falls back on; undefined when none. */
export function useParent(sheet: string): string | undefined {
  return useSettings(sheet).data?.values['parent'] ?? undefined;
}

/** A fiscal year start month the form accepts: a month number, 1 to 12. */
export const FISCAL_START_MONTH = /^(0?[1-9]|1[0-2])$/;

/** The fiscal year start month a sheet starts with. */
export const DEFAULT_FISCAL_START_MONTH = '1';

/** The sheet's fiscal year start month, 1 to 12. */
export function useFiscalStartMonth(sheet: string): number {
  return Number(useSettings(sheet).data?.values['fiscal-start-month'] || DEFAULT_FISCAL_START_MONTH);
}

/** A default grade the form accepts: blank (A) or a grade code (one to three capital letters); the server refuses one
 *  that is not a grade of the sheet. */
export const DEFAULT_GRADE = /^([A-Z]{1,3})?$/;

/** Grace days the form accepts: blank (off) or a whole number of days. */
export const GRACE_DAYS = /^(\d{1,4})?$/;

/** An escalation gap the form accepts: blank (off) or a whole number of days. */
export const ESCALATE_AFTER = /^(\d{1,4})?$/;

/** A maximum of open claims the form accepts: blank (none) or a whole number. */
export const MAX_OPEN = /^(\d{1,4})?$/;

/** A review SLA the form accepts: blank (none) or a whole number of days. */
export const REVIEW_SLA = /^(\d{1,4})?$/;

/** A score threshold the form accepts: blank (no band) or a whole number. */
export const SCORE_THRESHOLD = /^(-?\d{1,9})?$/;

/** The score log switch the form accepts: blank (off) or on. */
export const SCORE_LOG = /^(on)?$/;

/** The sheet's score thresholds; undefined while either is blank (no band). */
export function useScoreThresholds(sheet: string): { mid: bigint; high: bigint } | undefined {
  const values = useSettings(sheet).data?.values;
  const mid = values?.['score-mid'];
  const high = values?.['score-high'];
  if (mid == null || mid === '' || high == null || high === '') return undefined;
  return { mid: BigInt(mid), high: BigInt(high) };
}

/** The sheet's review SLA in days; undefined when blank (none). */
export function useReviewSla(sheet: string): number | undefined {
  const v = useSettings(sheet).data?.values['review-sla'];
  return v == null || v === '' ? undefined : Number(v);
}

/** The sheet's pending SLA in days; undefined when blank (none). */
export function usePendingSla(sheet: string): number | undefined {
  const v = useSettings(sheet).data?.values['pending-sla'];
  return v == null || v === '' ? undefined : Number(v);
}

/** The proof kinds listed (a claim above the proof threshold needs a proof of each); empty when none. */
export function useProofKinds(sheet: string): string[] {
  const v = useSettings(sheet).data?.values['proof-kinds'];
  return v == null || v === '' ? [] : v.split(',');
}

/** Whether a claim is review-late: REVIEW, and its review day plus the SLA days is before the sheet's today. */
export function isReviewLate(c: { status: string; reviewOn: string | null }, sla: number | undefined,
                             today: string | undefined): boolean {
  if (c.status !== 'REVIEW' || sla === undefined || today === undefined || c.reviewOn == null) return false;
  const d = new Date(c.reviewOn + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + sla);
  return d.toISOString().slice(0, 10) < today;
}

/** Whether a claim is pending-late: PENDING, and its pending day plus the SLA days is before the sheet's today. */
export function isPendingLate(c: { status: string; pendingOn: string | null }, sla: number | undefined,
                              today: string | undefined): boolean {
  if (c.status !== 'PENDING' || sla === undefined || today === undefined || c.pendingOn == null) return false;
  const d = new Date(c.pendingOn + 'T00:00:00Z');
  d.setUTCDate(d.getUTCDate() + sla);
  return d.toISOString().slice(0, 10) < today;
}

/** What a claim's live figures are worked from: the sheet's late percent (in force on the claim's date), terms and today (for its late charge), and its
 *  policy date (blank: the sheet's today), which decides how each claim rounds. */
export function useLate(sheet: string): Late {
  const settings = useSettings(sheet).data?.values;
  const data = useSettings(sheet).data;
  const pct = (date: string) => valueOn(data, 'late-pct', date, DEFAULT_LATE_PCT);
  const today = useSheetToday(sheet);
  const policyDate = settings?.['policy-date'] || today;
  // a grade's grace in force on a date (blank or never set: none)
  const grace = (grade: Grade, date: string) => Number(valueOn(data, `grace-${grade}`, date, '0'));
  // the rounding mode in force on a date (blank or never set: none, the policy date decides)
  const rounding = (date: string) => valueOn(data, 'rounding', date, '');
  return { pct, terms: useTerms(sheet), today, policyDate, grace, rounding };
}
