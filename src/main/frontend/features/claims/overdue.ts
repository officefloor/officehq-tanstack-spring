import { isDeferred, isOpen } from './claimsQuery';
import type { Claim } from './claimsQuery';
import { gradeOn } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';

/** A yyyy-MM-dd date moved on by a number of days (calendar arithmetic in UTC, so no DST drift). */
export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/** A claim's due-by: fixed when it was created (the terms-th business day after its date). */
export function dueBy(claim: Claim): string {
  return claim.dueBy;
}

/** Whether a claim is overdue: it is open (OPEN or PENDING), not deferred, and its due-by — plus
 *  the grace days of its person's grade, when `late` gives them (see {@link lateFrom}) — is before
 *  the sheet's today. */
export function isOverdue(claim: Claim, today: string, late?: Late): boolean {
  return isOpen(claim) && !isDeferred(claim, today) && (late ? lateFrom(claim, late) : dueBy(claim)) < today;
}

/** The grace days of a claim: those of its person's grade on the claim's date in force on that
 *  date; 0 when there are none (blank, or nothing recorded). */
export function graceDays(claim: Claim, late: Late): number {
  const person = late.persons?.get(claim.personId);
  if (!person || !late.graces) return 0;
  const v = inForceOn(late.graces[gradeOn(person, claim.date)] ?? [], claim.date)?.value;
  return v === null || v === undefined || v === '' ? 0 : Number(v);
}

/** The date a claim is overdue after and its late periods are counted from: its due-by plus its
 *  grace days. The due-by shown is unchanged. */
export function lateFrom(claim: Claim, late: Late): string {
  const g = graceDays(claim, late);
  return g === 0 ? dueBy(claim) : addDays(dueBy(claim), g);
}

/** What a claim's live figures depend on besides its rate and the floor: the sheet's today, its
 *  terms (days), its late percent (two decimals), its policy date (yyyy-MM-dd; the sheet's today when
 *  blank) and, by person and number, the date of each numbered claim (a correction rounds by the
 *  date of the claim it corrects). It also carries the sheet's cap (two decimals; null or absent for
 *  none), which holds each person's due-total, and each person's cut total in cents (by person id; absent:
 *  0): the cap covers a person's due-total plus their cut total. */
export type Late = { today: string; terms: number; latePct: string; policyDate: string; dates: Map<string, string>; cap?: string | null; floors?: DatedValue[]; latePcts?: DatedValue[];
  /** The cap by date (null: none): a person's due-total is held to the one in force on the date of their latest counting claim. */
  caps?: DatedValue[];
  /** The rounding mode by date (half-up, half-even; null: none, rounding goes by the policy date). */
  roundings?: DatedValue[];
  /** Each grade's grace days by date, and the sheet's people by id (whose grade on a claim's date picks them). */
  graces?: Record<string, DatedValue[]>; persons?: Map<number, Pick<Person, 'grade' | 'grades'>>;
  /** Each person's cut total in cents, by person id (a person not listed has none). */
  cuts?: Map<number, number> };

/** A dated setting's value (null: none) from its from-date (yyyy-MM-dd; null: the beginning of time). */
export type DatedValue = { from: string | null; value: string | null };

/** The value in force on a date: the one with the latest from-date on or before it; undefined when none is. */
export function inForceOn(values: DatedValue[], date: string): DatedValue | undefined {
  let best: DatedValue | undefined;
  for (const v of values) {
    if (v.from !== null && v.from > date) continue;
    if (best === undefined || (best.from ?? '') <= (v.from ?? '')) best = v;
  }
  return best;
}

/** The floor a sheet starts with, and its late percent: in force before every from-date. */
export const START_FLOOR = '1.00';
export const START_LATE_PCT = '0.00';

/** The floor in force on a claim's date (the sheet's floor as given when no dated floors are known). */
export function floorOn(late: Late, date: string, floor: string): string {
  if (!late.floors) return floor;
  return inForceOn(late.floors, date)?.value ?? START_FLOOR;
}

/** The cap in force on a date (null: none; the sheet's cap as given when no dated caps are known). */
export function capOn(late: Late, date: string): string | null {
  if (!late.caps) return late.cap ?? null;
  return inForceOn(late.caps, date)?.value ?? null;
}

/** The late percent in force on a claim's date. */
export function latePctOn(late: Late, date: string): string {
  if (!late.latePcts) return late.latePct;
  return inForceOn(late.latePcts, date)?.value ?? START_LATE_PCT;
}

/** The key a numbered claim's date is kept under in {@link Late.dates}. */
export function numberKey(personId: number, num: string): string {
  return `${personId}:${num}`;
}

/** The date a claim's live figures round by: its own, or for a correction the corrected claim's. */
export function roundDate(claim: Claim, late: Late): string {
  if (claim.corrects === null || claim.corrects === undefined) return claim.date;
  return late.dates.get(numberKey(claim.personId, claim.corrects)) ?? claim.date;
}

/** Whether a claim's live figures round half up rather than half to even: by the rounding mode in
 *  force on the date they round by when one is, else half up when dated before the policy date. */
export function halfUp(claim: Claim, late: Late): boolean {
  const d = roundDate(claim, late);
  const mode = late.roundings ? inForceOn(late.roundings, d)?.value : null;
  if (mode === 'half-up') return true;
  if (mode === 'half-even') return false;
  return d < late.policyDate;
}

/** A non-negative n / 10000 rounded to a whole number, half up or half to even. */
export function roundBasis(n: bigint, up: boolean): bigint {
  const q = n / 10000n;
  const r = n % 10000n;
  return r > 5000n || (r === 5000n && (up || q % 2n === 1n)) ? q + 1n : q;
}

/** Days in each late period: an overdue claim is charged once for every full period it is overdue. */
export const LATE_PERIOD_DAYS = 30;

/** Whole days from one yyyy-MM-dd date to a later one. */
function daysBetween(from: string, to: string): number {
  const utc = (d: string) => {
    const [y, m, day] = d.split('-').map(Number);
    return Date.UTC(y, m - 1, day);
  };
  return Math.round((utc(to) - utc(from)) / 86_400_000);
}

/**
 * A claim's late charge in whole cents on a figure (in cents): when it is open and overdue, for each
 * full 30 days past its due-by (plus its grace days), the late percent in force on that boundary date
 * (the due-by plus the grace, plus 30, 60, 90 ... days) of the figure plus the charges of the
 * boundaries before it (compounding), each rounded like its due (half up before the policy date, half to
 * even on or after it), the charges added up; a boundary whose percent is 0.00 adds nothing.
 * 0 otherwise. Never bound by a statement: it follows the sheet's today.
 */
export function lateCents(claim: Claim, figureCents: number, late: Late): number {
  // a waived claim bears no late charge, whatever its overdue state
  if (claim.waived || !isOverdue(claim, late.today, late)) return 0;
  const from = lateFrom(claim, late);
  const periods = Math.floor(daysBetween(from, late.today) / LATE_PERIOD_DAYS);
  const up = halfUp(claim, late);
  let total = 0;
  for (let n = 1; n <= periods; n++) {
    const [whole, frac = ''] = latePctOn(late, addDays(from, n * LATE_PERIOD_DAYS)).split('.');
    const pct = BigInt(Number(whole) * 100 + Number(frac.padEnd(2, '0')));
    if (pct === 0n) continue;
    const signed = BigInt(figureCents + total) * pct;
    const rounded = roundBasis(signed < 0n ? -signed : signed, up);
    total += Number(signed < 0n ? -rounded : rounded);
  }
  return total;
}
