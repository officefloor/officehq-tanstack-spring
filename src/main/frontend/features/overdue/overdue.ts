import { counts, isOpen, type Claim } from '../claims/claims';
import { gradesOf, heldOf, type Person } from '../people/people';
import { claimDue, graceDays, type Grace, type Rate, type OnDate } from '../rates/rates';
import { trimmedSum } from '../rates/due.slot';

/** A date (YYYY-MM-DD) plus a number of days, as YYYY-MM-DD; worked in UTC so no time zone shifts it. */
export function addDays(date: string, days: number): string {
  const [y, m, d] = date.split('-').map(Number);
  return new Date(Date.UTC(y, m - 1, d + days)).toISOString().slice(0, 10);
}

/** A claim's due-by: fixed when it was created (from the terms of its person's grade then); without one, its date plus
 *  the sheet's terms (days). */
export const dueBy = (claim: { date: string; dueBy?: string }, terms: number): string => claim.dueBy ?? addDays(claim.date, terms);

/** Whether a claim is overdue: OPEN or PENDING, not deferred, and its due-by plus its grace (days) is before the sheet's today. */
export function isOverdue(claim: Claim, terms: number, today: string | undefined, grace = 0): boolean {
  return today !== undefined && isOpen(claim) && !claim.deferred && addDays(dueBy(claim, terms), grace) < today;
}

/** {@link isOverdue} for a claim of a person, with the grace of the person's grade in force on the claim's date. */
export function isOverdueOf(claim: Claim, person: Person | undefined, terms: number, today: string | undefined, grace?: Grace): boolean {
  return isOverdue(claim, terms, today, graceDays(claim, gradesOf(person), grace));
}

/** A person's overdue claims that count (an OPEN claim of a person on hold does not), their number and the sum of
 *  their dues in hundredths (rounded by the sheet's policy date, as each claim's due is), late charges included (an n/a due adds nothing). */
export function personOverdue(person: Person, claims: Claim[], rates: Rate[] | undefined, floor: OnDate, terms: number,
                              today: string | undefined, latePct: OnDate, policyDate?: string, grace?: Grace, rounding?: OnDate): { count: number; total: bigint } {
  const held = heldOf(person);
  const late = { pct: latePct, terms, today, policyDate, grace, rounding };
  const overdue = claims.filter((c) => c.personId === person.id && counts(c, held) && isOverdueOf(c, person, terms, today, grace));
  return {
    count: overdue.length,
    total: overdue.reduce((s, c) => s + (claimDue(c, gradesOf(person), rates, floor, late) ?? 0n), 0n),
  };
}

/** The sheet's overdue count and overdue-total: everyone's added up, the total trimmed of the single highest and
 *  lowest person's overdue-total when there are three or more people ({@link trimmedSum}). */
export function sheetOverdue(people: Person[], claims: Claim[], rates: Rate[] | undefined, floor: OnDate, terms: number,
                             today: string | undefined, latePct: OnDate, policyDate?: string, grace?: Grace, rounding?: OnDate): { count: number; total: bigint } {
  let count = 0;
  const totals: bigint[] = [];
  for (const p of people) {
    const o = personOverdue(p, claims, rates, floor, terms, today, latePct, policyDate, grace, rounding);
    count += o.count;
    totals.push(o.total);
  }
  return { count, total: trimmedSum(totals) };
}
