import { counts, isOpen, type Claim } from '../claims/claims';
import { gradesOf, type Person } from '../people/people';
import { claimDue, type Rate } from '../rates/rates';

/** A date (YYYY-MM-DD) plus a number of days, as YYYY-MM-DD; worked in UTC so no time zone shifts it. */
export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/** A claim's due-by: fixed when it was created (from the terms of its person's grade then); without one, its date plus
 *  the sheet's terms (days). */
export const dueBy = (claim: { date: string; dueBy?: string }, terms: number): string => claim.dueBy ?? addDays(claim.date, terms);

/** Whether a claim is overdue: OPEN or PENDING, and its due-by is before the sheet's today. */
export function isOverdue(claim: Claim, terms: number, today: string | undefined): boolean {
  return today !== undefined && isOpen(claim) && dueBy(claim, terms) < today;
}

/** A person's overdue claims that count (an OPEN claim of a person on hold does not), their number and the sum of
 *  their dues in hundredths, late charges included (an n/a due adds nothing). */
export function personOverdue(person: Person, claims: Claim[], rates: Rate[] | undefined, floor: string, terms: number,
                              today: string | undefined, latePct: string): { count: number; total: bigint } {
  const held = person.held ? new Set([person.id]) : undefined;
  const late = { pct: latePct, terms, today };
  const overdue = claims.filter((c) => c.personId === person.id && counts(c, held) && isOverdue(c, terms, today));
  return {
    count: overdue.length,
    total: overdue.reduce((s, c) => s + (claimDue(c, gradesOf(person), rates, floor, late) ?? 0n), 0n),
  };
}
