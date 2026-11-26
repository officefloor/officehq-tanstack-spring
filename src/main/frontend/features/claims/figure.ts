import type { Person } from '../people/usePeople';
import { gradeOn } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import type { HalfRounding } from '../rates/useRates';
import { dueOf, hundredths, rateForClaim } from '../rates/useRates';
import type { Claim } from './useClaims';
import { deferredOn, dueBy, isBound, isCorrection, isOpen } from './useClaims';

/**
 * The figure (in hundredths) a claim adds to a due-total: its settled figure, else the figure its
 * person's last statement bound it to, else its live due at its person's grade's rate in force on
 * its date (at the grade the person had on that date): the rate figure alone, not floored (the
 * floor is applied before the late charge, in {@link claimDue}). Undefined when it has none.
 */
export function claimFigure(claim: Claim, person: Person, rates: Rate[] | undefined, floor: FloorOn,
                            late: Late): bigint | undefined {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  if (isBound(claim)) return claim.statedDue === null ? undefined : hundredths(claim.statedDue);
  const pct = rateForClaim(rates, gradeOn(person, claim.date), claim.date, claim.addedSeq);
  if (pct === undefined) return undefined;
  return dueOf(hundredths(claim.amount), hundredths(pct), halfOf(claim.roundsOn, late));
}

/**
 * How a claim rounds, by the date its rounding follows (`claim.roundsOn`: its own, or for a
 * correction the corrected claim's): half up when before the sheet's policy date (none set: its
 * today), half to even on or after it. A rounding mode in force on that date takes the policy
 * date's place.
 */
export function halfOf(roundsOn: string, late: Late): HalfRounding {
  const mode = late.rounding?.(roundsOn);
  if (mode === 'half-up') return 'up';
  if (mode === 'half-even') return 'even';
  const policy = late.policyDate ?? late.today;
  return policy !== undefined && roundsOn < policy ? 'up' : 'even';
}

/** The floor (hundredths) in force on a date: a claim's live due is at least the one on its date. */
export type FloorOn = (date: string) => bigint;

/**
 * What the late charge and a figure's rounding depend on: today, the late
 * percent (hundredths) in force on a date (a claim's charge uses the one on its date) and policy date (undefined: none set, its today is the policy date); and
 * the sheet's cap on a due-total (hundredths; undefined: no cap).
 */
export type Late = {
  today: string | undefined; pct: (date: string) => bigint; policyDate: string | undefined;
  /** The cap in force on a date (hundredths; undefined: none): a person's due-total is held to the one on the date of their latest claim that counts. */
  cap?: (date: string | undefined) => bigint | undefined;
  /** A person's cut total (hundredths) across the pools; the cap covers it with their due-total. Absent: 0. */
  cutOf?: (personId: number) => bigint;
  /** A claim's grace days (its person's grade's, in force on its date); absent: none. */
  grace?: (claim: Claim) => number;
  /** The rounding mode (half-up or half-even) in force on a date; null or absent: the policy date decides. */
  rounding?: (date: string) => string | null;
};

/** The date a claim's lateness counts from: its due-by plus its grace days (the due-by shown is unchanged). */
export function graceDueBy(claim: Claim, late: Pick<Late, 'grace'> | undefined): string {
  const days = late?.grace?.(claim) ?? 0;
  return days === 0 ? dueBy(claim) : addDays(dueBy(claim), days);
}

/** Whole days from one yyyy-mm-dd date to another. */
function daysBetween(from: string, to: string): number {
  return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000);
}

/**
 * The late charge (hundredths) on a claim whose figure is `figure`: while it is OPEN or PENDING and overdue,
 * for each full 30 days past its due-by plus its grace days, the late percent in force on that boundary date (that date plus 30, 60, ...
 * days) of the figure plus the charges of the boundaries before it (compounding), each rounded like a due, added up (a boundary at 0.00 adds nothing). A
 * statement binds it with the figure (a bound figure is the due shown then, charge included). Zero otherwise, always on a correction or a waived claim, and while deferred.
 */
export function lateCharge(claim: Claim, figure: bigint, late: Late): bigint {
  if (!isOpen(claim) || late.today === undefined || isCorrection(claim) || claim.waived || deferredOn(claim, late.today)) return 0n;
  const from = graceDueBy(claim, late);
  const days = daysBetween(from, late.today);
  const periods = days > 0 ? Math.floor(days / 30) : 0;
  const half = halfOf(claim.date, late);
  let total = 0n;
  for (let n = 1; n <= periods; n++) {
    const pct = late.pct(addDays(from, 30 * n));
    if (pct !== 0n) total += dueOf(figure + total, pct, half);
  }
  return total;
}

/** A yyyy-mm-dd date moved on a number of days. */
function addDays(date: string, days: number): string {
  return new Date(Date.parse(`${date}T00:00:00Z`) + days * 86_400_000).toISOString().slice(0, 10);
}

/**
 * The due (hundredths) a claim shows and totals: its figure raised to at least the floor in force
 * on its date, with the late charge worked out on that floored figure on top (floor before charge). A settled figure stays frozen;
 * a correction has no floor (nor charge).
 */
export function claimDue(claim: Claim, person: Person, rates: Rate[] | undefined, floor: FloorOn, late: Late): bigint | undefined {
  const figure = claimFigure(claim, person, rates, floor, late);
  if (figure === undefined) return undefined;
  if (claim.settledDue !== null || isBound(claim)) return figure;
  const floored = flooredDue(claim, figure, floor);
  return floored + lateCharge(claim, floored, late);
}

/** The greater of a claim's figure (hundredths) and the floor in force on its date; a correction has no floor. */
export function flooredDue(claim: Claim, due: bigint, floor: FloorOn): bigint {
  if (isCorrection(claim)) return due;
  const f = floor(claim.date);
  return due < f ? f : due;
}
