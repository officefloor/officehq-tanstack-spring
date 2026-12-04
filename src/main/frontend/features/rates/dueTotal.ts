import { countsLive, holdsOf, formatCents, isBound, toCents } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { gradeOn } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { claimDue, NA, rateFor } from './ratesQuery';
import type { Rate } from './ratesQuery';

/**
 * A person's due-total: the sum of their counting claims' figures as each claim shows it (a settled
 * claim's frozen figure, else a stated claim's bound figure, else live at the grade's rate on the
 * claim's date), skipping n/a; 0.00 with nothing that counts. When the grade has no rate on the
 * sheet's today it is n/a, unless a settled or stated claim, one priced at another grade, or one dated by today (priced at a rate since ended) keeps a figure: then it is the sum of
 * the figures there are. A live figure is raised to the sheet's floor; an OPEN, overdue claim's late charge is added on top. Their open (OPEN or PENDING) claims dated within one of their holds count for nothing, unless a statement binds them.
 */
export function dueTotal(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late): string {
  const held = holdsOf([person]);
  let cents = 0;
  let keptSettled = false;
  for (const c of claims) {
    if (c.personId !== person.id || !countsLive(c, held)) continue;
    const d = claimDue(c, rateFor(rates, gradeOn(person, c.date), c.date), floor, late);
    if (d === NA) continue;
    cents += toCents(d);
    // a settled or stated figure is kept; so is one priced at a grade other than today's
    if ((c.status === 'SETTLED' && c.settledDue !== null) || isBound(c) || gradeOn(person, c.date) !== gradeOn(person, today)
      // so is one priced at a rate in force on its date, though none is today (it has ended)
      || c.date <= today) {
      keptSettled = true;
    }
  }
  if (rateFor(rates, gradeOn(person, today), today) === undefined && !keptSettled) return NA;
  return formatCents(cents);
}
