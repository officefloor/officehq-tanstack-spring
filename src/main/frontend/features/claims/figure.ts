import type { Person } from '../people/usePeople';
import { gradeOn } from '../people/usePeople';
import type { Rate } from '../rates/useRates';
import { dueOf, hundredths, liveDueOf, rateOn } from '../rates/useRates';
import type { Claim } from './useClaims';
import { dueBy, isCorrection } from './useClaims';

/**
 * The figure (in hundredths) a claim adds to a due-total: its settled figure, else the figure its
 * person's last statement bound it to, else its live due at its person's grade's rate in force on
 * its date (at the grade the person had on that date), at least the sheet's floor (hundredths). Undefined when it has none.
 */
export function claimFigure(claim: Claim, person: Person, rates: Rate[] | undefined, floor: bigint): bigint | undefined {
  if (claim.settledDue !== null) return hundredths(claim.settledDue);
  if (claim.stated) return claim.statedDue === null ? undefined : hundredths(claim.statedDue);
  const pct = rateOn(rates, gradeOn(person, claim.date), claim.date);
  if (pct === undefined) return undefined;
  // A correction's due is its amount times the rate, with no floor.
  return isCorrection(claim) ? dueOf(hundredths(claim.amount), hundredths(pct))
    : liveDueOf(hundredths(claim.amount), hundredths(pct), floor);
}

/** What the late charge depends on: the sheet's terms (days), today and late percent (hundredths). */
export type Late = { terms: number; today: string | undefined; pct: bigint };

/** Whole days from one yyyy-mm-dd date to another. */
function daysBetween(from: string, to: string): number {
  return Math.round((Date.parse(`${to}T00:00:00Z`) - Date.parse(`${from}T00:00:00Z`)) / 86_400_000);
}

/**
 * The late charge (hundredths) on a claim whose figure is `figure`: while it is OPEN and overdue,
 * the late percent of the figure for every full 30 days past its due-by, rounded like a due. Never
 * bound by a statement: it follows the sheet's today. Zero otherwise, and always on a correction.
 */
export function lateCharge(claim: Claim, figure: bigint, late: Late): bigint {
  if (claim.status !== 'OPEN' || late.today === undefined || isCorrection(claim)) return 0n;
  const days = daysBetween(dueBy(claim, late.terms), late.today);
  const periods = days > 0 ? Math.floor(days / 30) : 0;
  return periods === 0 ? 0n : dueOf(figure * BigInt(periods), late.pct);
}

/** The due (hundredths) a claim shows and totals: its figure with its late charge on top. */
export function claimDue(claim: Claim, person: Person, rates: Rate[] | undefined, floor: bigint, late: Late): bigint | undefined {
  const figure = claimFigure(claim, person, rates, floor);
  return figure === undefined ? undefined : figure + lateCharge(claim, figure, late);
}
