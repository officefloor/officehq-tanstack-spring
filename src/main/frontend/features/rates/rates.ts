import { useQuery } from '@tanstack/react-query';
import { getJson } from '../../api/http';
import { useCurrentSheet } from '../session/session';
import { useSheetToday } from '../sheet/sheet';
import { datedOn, graceOn, START_FLOOR, START_LATE_PCT } from '../sheet/sheet';
import type { Late } from '../sheet/sheet';

/**
 * A grade's rate, applying from its from-date (null: from the beginning of time) through its to-date
 * (null: with no end). Its level is 0 (or absent) for the sheet's own rate, else how many sheets up the
 * parent chain (then a clone's source chain) it is inherited from. Its version is how many versions it has; it shows the
 * newest, the one in force.
 */
export type Rate = { grade: string; pct: string; from: string | null; to: string | null; level?: number; version?: number; forward?: number | null; earlier?: EarlierRate[] };

/**
 * A forward-only rate (one saved with a from-date on or after the sheet's today) applies only to claims
 * added after it was saved: those whose added number is above its `forward`. Claims added before keep
 * the value that applied to them — the first of its `earlier` values (newest first) that applies to
 * them — else an earlier-starting rate.
 */
export type EarlierRate = { pct: string; forward: number | null };

/** Whether a value forward-only from `forward` (none: for every claim) applies to a claim added at `added`. */
function appliesTo(forward: number | null | undefined, added: number | null | undefined): boolean {
  return forward == null || added == null || added > forward;
}

/** The percent of a rate that applies to a claim added at `added` (none: a claim not added yet); undefined when none does. */
function pctFor(r: Rate, added: number | null | undefined): string | undefined {
  if (appliesTo(r.forward, added)) return r.pct;
  return (r.earlier ?? []).find((e) => appliesTo(e.forward, added))?.pct;
}

/** Whether a rate is the sheet's own (not inherited from up its parent chain). */
export function isOwnRate(r: Rate): boolean {
  return (r.level ?? 0) === 0;
}

export const ratesKey = (sheet: string) => ['sheet', sheet, 'rates'] as const;

/** The rates set on the active sheet, by grade, then those it inherits up its parent chain. Kept under ['sheet', id]. */
export function useRates() {
  const [sheet] = useCurrentSheet();
  return useQuery({
    queryKey: ratesKey(sheet),
    queryFn: () => getJson<Rate[]>(`/api/sheets/${encodeURIComponent(sheet)}/rates`),
    enabled: sheet !== '',
  });
}

export const NA = 'n/a';

/** A two-decimal amount ("12.34", "-0.30") as exact hundredths. */
export function hundredths(v: string): bigint {
  const t = v.trim();
  const negative = t.startsWith('-');
  const [whole, frac = ''] = (negative ? t.slice(1) : t).split('.');
  const h = BigInt(whole || '0') * 100n + BigInt((frac + '00').slice(0, 2));
  return negative ? -h : h;
}

function show(h: bigint): string {
  const negative = h < 0n;
  const s = (negative ? -h : h).toString().padStart(3, '0');
  return `${negative ? '-' : ''}${s.slice(0, -2)}.${s.slice(-2)}`;
}

/** How a figure rounds to two decimals: half up (a half away from zero) or half to even. */
export type Rounding = 'HALF_UP' | 'HALF_EVEN';

/**
 * How a claim's live figures round: by its roundOn date (its own date; a correction's is the date of
 * the claim it corrects) — by the sheet's rounding mode in force on that date when one is; else half up
 * when that is before the sheet's policy date, else half to even.
 */
export function roundingOf(claim: { date: string; roundOn?: string }, late: Late): Rounding {
  const on = claim.roundOn ?? claim.date;
  // the sheet's rounding mode in force on that date, when one is, decides
  const mode = datedOn(late.roundings, on, '');
  if (mode === 'half-up') return 'HALF_UP';
  if (mode === 'half-even') return 'HALF_EVEN';
  return on < late.policy ? 'HALF_UP' : 'HALF_EVEN';
}

/**
 * An amount times a percent, divided by 100, rounded to two decimals the given way (half to even —
 * banker's rounding — unless told half up) — computed exactly. Both are two-decimal strings; rates
 * are never negative, an amount is negative for a correction (rounded the same way, by its size).
 */
export function applyRate(amount: string, pct: string, rounding: Rounding = 'HALF_EVEN'): string {
  const product = hundredths(amount) * hundredths(pct); // in 1/10000 of a cent
  const size = product < 0n ? -product : product;
  let cents = size / 10000n;
  const rest = size % 10000n;
  if (rest > 5000n || (rest === 5000n && (rounding === 'HALF_UP' || cents % 2n === 1n))) cents += 1n;
  return show(product < 0n ? -cents : cents);
}

/**
 * An amount times a share, divided by 100, times a rate, divided by 100, rounded to two decimals the
 * given way — computed exactly. All three are two-decimal strings.
 */
export function applyShareRate(amount: string, share: string, pct: string, rounding: Rounding = 'HALF_EVEN'): string {
  const product = hundredths(amount) * hundredths(share) * hundredths(pct); // in 1/100000000 of a cent
  const size = product < 0n ? -product : product;
  let cents = size / 100000000n;
  const rest = size % 100000000n;
  if (rest > 50000000n || (rest === 50000000n && (rounding === 'HALF_UP' || cents % 2n === 1n))) cents += 1n;
  return show(product < 0n ? -cents : cents);
}

/** A correction: a claim with a negative amount. Its due has no floor and no late charge. */
export function isCorrection(claim: { amount: string }): boolean {
  return hundredths(claim.amount) < 0n;
}

/**
 * A sheet total of people's figures: added up exactly, skipping n/a, leaving out the single highest
 * and the single lowest figure when three or more people have one.
 */
export function trimmedSum(values: string[]): string {
  const known = values.filter((v) => v !== NA).map(hundredths);
  let total = known.reduce((t, v) => t + v, 0n);
  if (known.length >= 3) {
    const max = known.reduce((a, b) => (b > a ? b : a));
    const min = known.reduce((a, b) => (b < a ? b : a));
    total -= max + min;
  }
  return show(total);
}

/** Two-decimal values added up exactly, skipping n/a. */
export function sumKnown(values: string[]): string {
  return show(values.filter((v) => v !== NA).reduce((t, v) => t + hundredths(v), 0n));
}

/** One two-decimal value less another, exactly ("-1.50" when lower). */
export function difference(value: string, less: string): string {
  return show(hundredths(value) - hundredths(less));
}

/**
 * Equal shares of 100.00 for a number of parties, in order: each 100.00 / count rounded half to even
 * to two decimals, the remainder (100.00 less the shares added up) going to the first.
 */
export function equalShares(count: number): string[] {
  if (count <= 0) return [];
  const n = BigInt(count);
  let each = 10000n / n;
  const rest = 10000n % n;
  if (rest * 2n > n || (rest * 2n === n && each % 2n === 1n)) each += 1n;
  const shares = Array.from({ length: count }, () => each);
  shares[0] += 10000n - each * n;
  return shares.map(show);
}

/**
 * Figures each weighted by a percent share — the sum of figure times share divided by 100 — computed
 * exactly and rounded once, half to even, to two decimals. n/a figures are skipped.
 */
export function weightedSum(parts: { value: string; pct: string }[]): string {
  const product = parts
    .filter((p) => p.value !== NA)
    .reduce((t, p) => t + hundredths(p.value) * hundredths(p.pct), 0n); // in 1/10000 of a cent
  const size = product < 0n ? -product : product;
  let cents = size / 10000n;
  const rest = size % 10000n;
  if (rest > 5000n || (rest === 5000n && cents % 2n === 1n)) cents += 1n;
  return show(product < 0n ? -cents : cents);
}

/** What a due-total may reach under the cap: the cap less the cut total (none: no cut), not below 0.00. */
function capLimit(cap: string, cut: string | null | undefined): bigint {
  const limit = hundredths(cap) - (cut == null || cut === '' ? 0n : hundredths(cut));
  return limit > 0n ? limit : 0n;
}

/**
 * A due-total held to the cap: at most the cap less the person's cut total (not below 0.00) when
 * there is a cap; n/a is not capped.
 */
export function capTotal(total: string, cap: string | null | undefined, cut?: string | null): string {
  if (total === NA || cap == null || cap === '') return total;
  const limit = capLimit(cap, cut);
  return hundredths(total) > limit ? show(limit) : total;
}

/**
 * How far a due-total is above the cap less the person's cut total (0.00 when it is not, or there is
 * no cap, or it is n/a).
 */
export function excessOver(total: string, cap: string | null | undefined, cut?: string | null): string {
  if (total === NA || cap == null || cap === '') return '0.00';
  const d = hundredths(total) - capLimit(cap, cut);
  return show(d > 0n ? d : 0n);
}

/**
 * A grade's rate (two-decimal percent) in force on a date (yyyy-mm-dd): the one whose from-date is
 * the latest on or before it, a rate with no from-date applying from the beginning of time.
 * Undefined when no rate applies on that date, or when that rate's to-date is before it. With none of
 * the sheet's own, the parent's in force then, and so on up to three sheets up the chain.
 */
export function rateOn(rates: Rate[], grade: string | undefined, date: string): string | undefined {
  return rateFor(rates, grade, date, false, undefined);
}

/**
 * The grade's rate that applies to a claim dated `date` added at `added` (none: a claim not added yet):
 * as `rateOn`, but a forward-only rate saved after the claim was added does not apply to it.
 */
export function claimRateOn(rates: Rate[], grade: string | undefined, date: string, added: number | null | undefined): string | undefined {
  return rateFor(rates, grade, date, true, added);
}

function rateFor(rates: Rate[], grade: string | undefined, date: string, forClaim: boolean, added: number | null | undefined): string | undefined {
  const top = rates.reduce((m, r) => Math.max(m, r.level ?? 0), 0);
  for (let level = 0; level <= top; level++) {
    const pct = rateAt(rates, grade, date, level, forClaim, added);
    if (pct !== undefined) return pct;
  }
  return undefined;
}

function rateAt(rates: Rate[], grade: string | undefined, date: string, level: number, forClaim: boolean, added: number | null | undefined): string | undefined {
  let best: Rate | undefined;
  let bestPct: string | undefined;
  for (const r of rates) {
    if ((r.level ?? 0) !== level || r.grade !== grade || (r.from !== null && r.from > date)) continue;
    const pct = forClaim ? pctFor(r, added) : r.pct;
    if (pct === undefined) continue;
    if (best === undefined || (best.from ?? '') < (r.from ?? '')) {
      best = r;
      bestPct = pct;
    }
  }
  if (best?.to != null && best.to < date) return undefined;
  return bestPct;
}

/** Each grade's rate (two-decimal percent) in force on a date, for grades that have one then. */
export function ratesOn(rates: Rate[], date: string): Map<string, string> {
  const byGrade = new Map<string, string>();
  for (const g of new Set(rates.map((r) => r.grade))) {
    const pct = rateOn(rates, g, date);
    if (pct !== undefined) byGrade.set(g, pct);
  }
  return byGrade;
}

/** Each grade's rate in force on the sheet's today, for grades that have one then. */
export function useRateByGrade(): Map<string, string> {
  const rates = useRates();
  const today = useSheetToday();
  return ratesOn(rates.data ?? [], today);
}

/**
 * An amount's due for a grade on a date at the rate alone (two decimals; the floor is applied before
 * the late charge — see `claimDue`): n/a when no rate of the grade applies on that date.
 */
export function dueOn(amount: string, grade: string | undefined, rates: Rate[], date: string, rounding: Rounding = 'HALF_EVEN', added?: number | null): string {
  const pct = claimRateOn(rates, grade, date, added);
  if (pct === undefined) return NA;
  return applyRate(amount, pct, rounding);
}

type DueClaim = { amount: string; date: string; addedSeq?: number | null; roundOn?: string; status: string; settledDue: string | null; stated?: boolean; statedDue?: string | null; dueBy?: string | null; deferred?: boolean; waived?: boolean };

/** The figure a claim keeps whatever rates or grades do: settled, else bound by its statement; null when live. */
export function fixedDue(claim: DueClaim): string | null {
  return claim.settledDue ?? (isBound(claim) ? (claim.statedDue ?? null) : null);
}

/** Whether a claim is bound by its statement: stated (a PENDING claim too, like any claim that counts). */
export function isBound(claim: DueClaim): boolean {
  return !!claim.stated;
}

/** Whole days from one date (yyyy-mm-dd) to another. */
function daysBetween(from: string, to: string): number {
  const utc = (d: string) => {
    const [y, m, day] = d.split('-').map(Number);
    return Date.UTC(y, m - 1, day);
  };
  return Math.round((utc(to) - utc(from)) / 86_400_000);
}

/** A date (yyyy-mm-dd) some whole days later. */
function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/**
 * The late charge on a claim whose figure (bound, else the live rate figure alone) is `base`: an OPEN (or PENDING) claim whose
 * due-by (fixed when it was created; else its date plus the terms) is before today gains, for every full 30 days
 * it is overdue, the late percent in force on that boundary date (its due-by plus 30, 60, 90 ... days) of its
 * figure plus the charges of the boundaries before it (compounding), each rounded to two decimals by the claim's rounding, added up; a boundary at 0.00 adds nothing.
 * Bound with the due by a statement. With grace days in force on the claim's date for `grade` (its person's
 * grade then), the overdue days and the boundaries count from its due-by plus the grace. None while the
 * claim is deferred.
 */
export function lateCharge(claim: DueClaim, base: string, late: Late, grade?: string): string {
  // a claim deferred on today is not overdue: it gains no charge until its deferral ends
  if (base === NA || (claim.status !== 'OPEN' && claim.status !== 'PENDING') || isCorrection(claim) || claim.deferred || claim.waived) return '0.00';
  const dueBy = addDays(claim.dueBy ?? addDays(claim.date, late.terms), graceOn(late, grade, claim.date));
  const overdueDays = daysBetween(dueBy, late.today);
  const periods = overdueDays > 0 ? Math.floor(overdueDays / 30) : 0;
  const charges: string[] = [];
  for (let i = 1; i <= periods; i++) {
    const pct = latePctOn(addDays(dueBy, 30 * i), late);
    // compounding: the percent applies to the figure plus the charges of the boundaries before it
    const on = charges.length === 0 ? base : sumKnown([base, ...charges]);
    if (hundredths(pct) !== 0n) charges.push(applyRate(on, pct, roundingOf(claim, late)));
  }
  return charges.length === 0 ? '0.00' : sumKnown(charges);
}

/** The late percent in force on a date (the sheet's starting one before any recorded). */
function latePctOn(on: string, late: Late): string {
  return late.pcts ? datedOn(late.pcts, on, START_LATE_PCT) : late.pct;
}

/** A claim's floor: the one in force on its date (the sheet's starting one before any recorded). */
function floorOn(claim: DueClaim, late: Late, floor: string): string {
  return late.floors ? datedOn(late.floors, claim.date, START_FLOOR) : floor;
}

/**
 * A claim's due figure: the one fixed when it was settled (its late charge frozen in), else the one
 * its person's last statement bound as shown then (its late charge included; n/a when it was), else live at
 * the rate on its date (n/a when no rate) raised to the sheet's floor in force on its date when below it, with the late
 * charge worked out on that floored figure on top (a correction has no floor and no charge).
 */
export function claimDue(claim: DueClaim, grade: string | undefined, rates: Rate[], floor: string, late: Late): string {
  if (claim.settledDue !== null) return claim.settledDue;
  // a statement binds the due as shown then, its late charge and floor included
  if (isBound(claim)) return claim.statedDue ?? NA;
  const base = dueOn(claim.amount, grade, rates, claim.date, roundingOf(claim, late), claim.addedSeq);
  if (base === NA) return NA;
  if (isCorrection(claim)) return sumKnown([base, lateCharge(claim, base, late, grade)]);
  // the floor first, then the late charge worked out on the floored figure
  const min = floorOn(claim, late, floor);
  const floored = hundredths(base) < hundredths(min) ? show(hundredths(min)) : base;
  return sumKnown([floored, lateCharge(claim, floored, late, grade)]);
}
