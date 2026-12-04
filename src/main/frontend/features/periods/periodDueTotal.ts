import { countsLive, formatCents, holdsOf, toCents } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { gradeOn } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { claimDue, NA, rateFor } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import type { Period } from './periodsQuery';

/** A period's due-total: the due of the counting claims dated in it, as each claim shows it,
 *  skipping n/a and the open claims dated within a hold of their person (a live figure raised to the sheet's floor, an overdue claim's late charge on top); 0.00 with nothing that counts. A closed period keeps the total fixed when closed. */
export function periodDueTotal(period: Period, people: Person[], claims: Claim[], rates: Rate[], floor: string, late: Late): string {
  if (period.closed && period.closedTotal !== null) return period.closedTotal;
  const byId = new Map(people.map((p) => [p.id, p]));
  const held = holdsOf(people);
  let cents = 0;
  for (const c of claims) {
    if (!countsLive(c, held) || c.date < period.from || c.date > period.to) continue;
    const person = byId.get(c.personId);
    if (person === undefined) continue;
    const d = claimDue(c, rateFor(rates, gradeOn(person, c.date), c.date), floor, late);
    if (d !== NA) cents += toCents(d);
  }
  return formatCents(cents);
}
