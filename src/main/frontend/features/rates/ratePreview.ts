import { formatCents, isOpen, toCents } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { gradeOn } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { claimDue, NA, rateFor, claimRate } from './ratesQuery';
import type { Rate } from './ratesQuery';

/**
 * A candidate rate's effect on a grade, nothing saved: of the OPEN and PENDING claims of people on
 * the grade (the grade in force on the claim's date), how many would show a different due were the
 * candidate the grade's rate on every date (for every claim), and the sum of the differences (new due minus current
 * due, two decimals; a current n/a counts as 0.00). The current due is the one the claim shows: a
 * forward-only rate saved after the claim was added does not price it. A claim bound by a statement keeps its figure,
 * so it does not change; a settled claim is not counted.
 */
export function previewRate(people: Person[], claims: Claim[], rates: Rate[], grade: string, pct: string,
  floor: string, late: Late): { count: number; diff: string } {
  const candidate: Rate[] = [...rates.filter((r) => r.grade !== grade), { grade, from: null, pct, to: null }];
  const byId = new Map(people.map((p) => [p.id, p]));
  let count = 0;
  let cents = 0;
  for (const c of claims) {
    const person = byId.get(c.personId);
    if (!person || !isOpen(c) || gradeOn(person, c.date) !== grade) continue;
    const now = claimDue(c, claimRate(rates, grade, c), floor, late);
    const then = claimDue(c, rateFor(candidate, grade, c.date), floor, late);
    if (now === then) continue;
    count += 1;
    cents += (then === NA ? 0 : toCents(then)) - (now === NA ? 0 : toCents(now));
  }
  return { count, diff: formatCents(cents) };
}
