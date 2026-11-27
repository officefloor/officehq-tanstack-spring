import type { Claim } from '../claims/claims';
import { counts, heldIds, isOpen } from '../claims/claims';
import type { Person } from '../people/people';
import { claimDue, sumKnown } from '../rates/rates';
import type { Rate } from '../rates/rates';
import type { Late } from '../sheet/sheet';
import { graceOn } from '../sheet/sheet';
import { gradeOn } from '../people/people';

/** A date (yyyy-mm-dd) plus a number of days, as yyyy-mm-dd. */
export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/**
 * A claim's due-by: fixed when the claim was created (the terms-th business day after its date,
 * skipping weekends and the sheet's holidays then); a claim without one takes its date plus the sheet's terms (days).
 */
export function dueBy(claim: Claim, terms: number): string {
  return claim.dueBy ?? addDays(claim.date, terms);
}

/**
 * A claim is overdue when it is OPEN (or PENDING) and its due-by is before the sheet's today — unless
 * it is deferred (until a date after the sheet's today). With grace days (those in force on the claim's
 * date for its person's grade then — see `graceOn`), its due-by plus them must be before today.
 */
export function isOverdue(claim: Claim, terms: number, today: string, grace = 0): boolean {
  return isOpen(claim.status) && !claim.deferred && addDays(dueBy(claim, terms), grace) < today;
}

/**
 * A person's overdue figures: how many of their claims that count are overdue (a person's OPEN claims
 * dated within a hold count in none), and those claims' due figures added up (skipping n/a).
 */
export function personOverdue(
  person: Person,
  claims: Claim[],
  rates: Rate[],
  floor: string,
  terms: number,
  today: string,
  late: Late,
): { count: number; total: string } {
  const held = heldIds([person]);
  const overdue = claims.filter(
    (c) => c.personId === person.id && counts(c, held) && isOverdue(c, terms, today, graceOn(late, gradeOn(person, c.date), c.date)),
  );
  return { count: overdue.length, total: sumKnown(overdue.map((c) => claimDue(c, gradeOn(person, c.date), rates, floor, { ...late, terms, today }))) };
}
