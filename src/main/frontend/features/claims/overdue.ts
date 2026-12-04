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
