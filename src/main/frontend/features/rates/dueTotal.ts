import { countsLive, formatCents, toCents } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import type { Person } from '../people/peopleQuery';
import { claimDue, NA, rateFor } from './ratesQuery';
import type { Rate } from './ratesQuery';

/**
 * A person's due-total: the sum of their counting claims' figures as each claim shows it (a settled
 * claim's frozen figure, else a stated claim's bound figure, else live at the grade's rate on the
 * claim's date), skipping n/a; 0.00 with nothing that counts. When the grade has no rate on the
 * sheet's today it is n/a, unless a settled or stated claim keeps a figure: then it is the sum of
 * the figures there are. A live figure is raised to the sheet's floor; an OPEN, overdue claim's late charge is added on top. While the person is on hold their OPEN claims count for nothing.
 */
export function dueTotal(person: Person, claims: Claim[], rates: Rate[], today: string, floor: string, late: Late): string {
  const held = person.held ? new Set([person.id]) : new Set<number>();
  let cents = 0;
  let keptSettled = false;
  for (const c of claims) {
    if (c.personId !== person.id || !countsLive(c, held)) continue;
    const d = claimDue(c, rateFor(rates, person.grade, c.date), floor, late);
    if (d === NA) continue;
    cents += toCents(d);
    if ((c.status === 'SETTLED' && c.settledDue !== null) || c.stated) keptSettled = true;
  }
  if (rateFor(rates, person.grade, today) === undefined && !keptSettled) return NA;
  return formatCents(cents);
}
