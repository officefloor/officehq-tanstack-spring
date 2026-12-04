import type { Claim } from './claimsQuery';

/** A yyyy-MM-dd date moved on by a number of days (calendar arithmetic in UTC, so no DST drift). */
export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/** A claim's due-by: its date plus the sheet's terms (days). */
export function dueBy(claim: Claim, terms: number): string {
  return addDays(claim.date, terms);
}

/** Whether a claim is overdue: it is OPEN and its due-by is before the sheet's today. */
export function isOverdue(claim: Claim, terms: number, today: string): boolean {
  return claim.status === 'OPEN' && dueBy(claim, terms) < today;
}

/** What a claim's late charge depends on: the sheet's today, its terms (days) and its late percent
 *  (two decimals). */
export type Late = { today: string; terms: number; latePct: string };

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
 * A claim's late charge in whole cents on a figure (in cents): when it is OPEN and overdue, the late
 * percent of the figure for every full 30 days past its due-by, rounded half to even like a due;
 * 0 otherwise. Never bound by a statement: it follows the sheet's today.
 */
export function lateCents(claim: Claim, figureCents: number, late: Late): number {
  if (!isOverdue(claim, late.terms, late.today)) return 0;
  const periods = Math.floor(daysBetween(dueBy(claim, late.terms), late.today) / LATE_PERIOD_DAYS);
  if (periods <= 0) return 0;
  const [whole, frac = ''] = late.latePct.split('.');
  const pct = BigInt(Number(whole) * 100 + Number(frac.padEnd(2, '0')));
  const n = BigInt(figureCents) * pct * BigInt(periods);
  const q = n / 10000n;
  const r = n % 10000n;
  return Number(r > 5000n || (r === 5000n && q % 2n === 1n) ? q + 1n : q);
}
