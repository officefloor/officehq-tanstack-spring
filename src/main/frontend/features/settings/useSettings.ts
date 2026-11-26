import { useLiveReads } from '../../api/liveReads';
import { useCallback, useMemo } from 'react';
import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import type { FloorOn } from '../claims/figure';
import { hundredths } from '../rates/useRates';
import { gradeOn, usePeople } from '../people/usePeople';
import { cutTotalOf, usePools } from '../pools/usePools';
import type { Claim } from '../claims/useClaims';

/**
 * The sheet's settings, each as in force on the sheet's today (the dated ones in full in `dated`): the clerk limit is a two-decimal string, or null for no limit; the floor
 * (a claim's live due is at least it) is a two-decimal string; the terms are a whole number of
 * days (a claim's due-by is its date plus them); the late percent (an overdue claim's due gains it,
 * of its figure, per full 30 days overdue) is a two-decimal string.
 */
export type Settings = {
  clerkLimit: string | null; floor: string; terms: number; latePct: string;
  /** The rounding policy date (yyyy-mm-dd); null: none set, the sheet's today is the policy date. */
  policyDate: string | null;
  /** Period numbering from (yyyy-mm-dd); null: off. */
  periodNumberingFrom: string | null;
  /** Each grade's own terms, in days; null: the grade uses the sheet's terms. */
  gradeTerms: Partial<Record<string, number | null>>;
  /** The cap on a person's due-total, a two-decimal string; null: no cap. */
  cap: string | null;
  /** The proof threshold in force on the sheet's today, a two-decimal string; null: none. */
  proofThreshold: string | null;
  /** The note threshold in force on the sheet's today, a two-decimal string; null: none. */
  noteThreshold: string | null;
  /** The review threshold in force on the sheet's today, a two-decimal string; null: none. */
  reviewThreshold?: string | null;
  /** Every recorded value of each dated key, by from-date. */
  dated: Partial<Record<DatedKey, DatedValue[]>>;
  /** The permission matrix: each action's roles, comma separated; null: blank, the standing rule. */
  permissions: Partial<Record<PermAction, string | null>>;
  /** Grace days: a change of today closes each open period whose to-date plus them is before it; null: off. */
  graceDays: number | null;
  /** Escalation gap in days: reminding a claim whose previous reminder was at least this many days before today escalates it (once); null: off. */
  escalateAfter: number | null;
  /** The maximum of OPEN or PENDING claims per person: opening one more is refused; null: none. */
  maxOpen?: number | null;
  /** Review SLA in days: a REVIEW claim whose review day plus it is before today is review-late; null: none. */
  reviewSla?: number | null;
  pendingSla?: number | null;
  /** The mid score threshold, a whole number; null: none (no band). */
  scoreMid?: number | null;
  /** The high score threshold, a whole number; null: none (no band). */
  scoreHigh?: number | null;
  /** The score log switch: while on, a change of today records each person's score on the day being left. */
  scoreLog?: boolean;
  /** The entry date (yyyy-mm-dd): while set, a new claim's default date in place of the sheet's today; null: off. */
  entryDate: string | null;
  /** The pot, a two-decimal string, shared out over each balanced pool as its members' cuts; null: none. */
  pot: string | null;
  /** The parent sheet's id (a grade with no rate here takes the parent's, up to three levels up); null: none. */
  parent: string | null;
  /** The fiscal year's start month, 1 to 12 (1 unless set). */
  fiscalStartMonth: number;
  /** The alert threshold, a two-decimal string: a person whose due-total rises above it is alerted; null: off. */
  alertThreshold: string | null;
  /** The proof kinds, comma separated (receipt, photo): a claim above its proof threshold needs a proof of each to be settled or approved; null: none. */
  proofKinds?: string | null;
  /** The default grade (A, B or C) a quick-added person, or an import line with a blank grade, takes; null: A. */
  defaultGrade?: string | null;
  /** The current policy version: the number of changes made to the policy settings (0 before the first). */
  policyVersion?: number;
  /** Each policy version, in the order made: the policy setting it changed and its from-date (null: every date). */
  policyVersions?: PolicyVersion[];
};

/** A policy version: a change to one of the rounding mode, floor, cap, terms, late percent and clerk limit. */
export type PolicyVersion = { number: number; key: string; from: string | null };

/**
 * The policy version in force on a date: the number of versions whose from-date is on or before it
 * (a version with no from-date always counts).
 */
export function policyVersionOn(settings: Settings | undefined, date: string): number {
  return (settings?.policyVersions ?? []).filter((v) => v.from === null || v.from <= date).length;
}

/**
 * The fiscal year a date (yyyy-mm-dd) falls in, FY<yyyy>: named by the calendar year of the first
 * day of the fiscal year that contains it (one starting on the first of the start month).
 */
export function fiscalYearOf(date: string, startMonth: number): string {
  const year = Number(date.slice(0, 4));
  const month = Number(date.slice(5, 7));
  return `FY${month >= startMonth ? year : year - 1}`;
}

/** The actions the permission matrix covers, in the order they are shown. */
export const PERM_ACTIONS = ['open', 'settle', 'void', 'reassign', 'close', 'reopen', 'today'] as const;
export type PermAction = (typeof PERM_ACTIONS)[number];

export const settingsKey = (sheetId: string) => ['sheet', sheetId, 'settings'] as const;

export function useSettings(sheetId: string) {
  const { live, suffix } = useLiveReads();
  return useQuery({
    queryKey: [...settingsKey(sheetId), ...suffix],
    queryFn: () => getJson<Settings>(`/api/sheets/${encodeURIComponent(sheetId)}/settings`, { live }),
  });
}

/** A dated setting's value recorded from a date (null: none, the setting cleared). */
export type DatedValue = { from: string; value: string | null };

/** The keys whose values are dated. */
export type DatedKey = 'clerk-limit' | 'floor' | 'terms' | 'late-pct' | 'terms-A' | 'terms-B' | 'terms-C' | 'cap' | 'proof-threshold' | 'note-threshold'
  | 'grace-A' | 'grace-B' | 'grace-C' | 'proof-threshold-A' | 'proof-threshold-B' | 'proof-threshold-C' | 'rounding' | 'review-threshold'
  | 'clerk-limit-A' | 'clerk-limit-B' | 'clerk-limit-C';

/** The value each dated key starts with, before its first from-date (none for the others). */
const START: Partial<Record<DatedKey, string>> = { floor: '1.00', 'late-pct': '0.00', terms: '14' };

/**
 * The value of a dated key in force on a date: the one with the latest from-date on or before it,
 * else the key's starting value (1.00 floor, 0.00 late percent, 14 terms; none for the others).
 * Null when none is in force, or the date is not known yet.
 */
export function valueOn(settings: Settings | undefined, key: DatedKey, date: string | undefined): string | null {
  let best: DatedValue | undefined;
  if (date !== undefined) {
    for (const v of settings?.dated?.[key] ?? []) {
      if (v.from <= date && (best === undefined || v.from > best.from)) best = v;
    }
  }
  return best !== undefined ? best.value : START[key] ?? null;
}

/** The floor (hundredths) in force on a date: a claim's live due is at least the one on its date. */
export function useFloor(sheetId: string): FloorOn {
  const settings = useSettings(sheetId).data;
  return useCallback((date: string) => hundredths(valueOn(settings, 'floor', date) ?? '1.00'), [settings]);
}

/** The late percent (hundredths) in force on a date: an overdue claim's charge uses the one on its date. */
export function useLatePct(sheetId: string): (date: string) => bigint {
  const settings = useSettings(sheetId).data;
  return useCallback((date: string) => hundredths(valueOn(settings, 'late-pct', date) ?? '0.00'), [settings]);
}

/** The sheet's rounding policy date; undefined when none is set (its today is the policy date). */
export function usePolicyDate(sheetId: string): string | undefined {
  return useSettings(sheetId).data?.policyDate ?? undefined;
}

/** The rounding mode (half-up or half-even) in force on a date; null: none, the policy date decides. */
export function useRounding(sheetId: string): (date: string) => string | null {
  const settings = useSettings(sheetId).data;
  return useCallback((date: string) => valueOn(settings, 'rounding', date), [settings]);
}

/**
 * The cap on a due-total in force on a date, in hundredths; undefined when there is none. A person's
 * due-total is held to the one in force on the date of their latest claim that counts.
 */
export function useCap(sheetId: string): (date: string | undefined) => bigint | undefined {
  const settings = useSettings(sheetId).data;
  return useCallback((date: string | undefined) => {
    const cap = valueOn(settings, 'cap', date);
    return cap === null ? undefined : hundredths(cap);
  }, [settings]);
}

/**
 * A claim's grace days: those of its person's grade on the claim's date, in force on the claim's
 * date (0 when that grade has none then). It is overdue only once its due-by plus them is before
 * the sheet's today, and its late charge's 30-day boundaries are counted from there.
 */
export function useGrace(sheetId: string): (claim: Claim) => number {
  const settings = useSettings(sheetId).data;
  const people = usePeople(sheetId).data;
  return useCallback((claim: Claim) => {
    const person = people?.find((p) => p.id === claim.personId);
    if (person === undefined) return 0;
    const grade = gradeOn(person, claim.date);
    const v = valueOn(settings, `grace-${grade}` as DatedKey, claim.date);
    return v === null || v === '' ? 0 : Number(v);
  }, [settings, people]);
}

/**
 * What a claim's late charge and rounding depend on: today, the late percent by date and the
 * policy date (a claim's due-by is its own), and the rounding mode by date (it takes the policy date's place); its grade's grace days; and the cap by date a due-total is held to (the one on the date of the person's latest claim that counts),
 * less each person's cut total across the pools.
 */
export function useLate(sheetId: string, today: string | undefined) {
  const pct = useLatePct(sheetId);
  const policyDate = usePolicyDate(sheetId);
  const cap = useCap(sheetId);
  const grace = useGrace(sheetId);
  const rounding = useRounding(sheetId);
  const pools = usePools(sheetId).data;
  const cutOf = useCallback((personId: number) => cutTotalOf(pools ?? [], personId), [pools]);
  return useMemo(() => ({ today, pct, policyDate, cap, grace, rounding, cutOf }),
    [today, pct, policyDate, cap, grace, rounding, cutOf]);
}
