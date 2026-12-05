import { countsLive, formatCents, holdsOf, toCents } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import type { Late } from '../claims/overdue';
import { gradeOn } from '../people/peopleQuery';
import type { Person } from '../people/peopleQuery';
import { claimDue, NA, claimRate } from '../rates/ratesQuery';
import type { Rate } from '../rates/ratesQuery';
import type { Period } from './periodsQuery';

/** A claim's status at the end of a day (yyyy-MM-dd), as its status log records it: the status of
 *  its last log line made on or before that day; undefined when it was added after it. */
export function statusAsOf(claim: Claim, day: string): Claim['status'] | undefined {
  let status: Claim['status'] | undefined;
  for (const line of claim.log ?? []) if (line.on <= day) status = line.status;
  return status;
}

/** A person's live due-total for a period, in cents: the due (as each claim shows it now) of their
 *  claims whose due-by falls in it (a claim's period is the one containing its due-by) that counted
 *  by the status they had at the end of its last day, skipping n/a, their deferred claims and their
 *  open claims dated within one of their holds. */
function personLiveCents(period: Period, person: Person, claims: Claim[], rates: Rate[], floor: string, late: Late): number {
  const held = holdsOf([person]);
  let cents = 0;
  for (const c of claims) {
    if (c.personId !== person.id || c.dueBy < period.from || c.dueBy > period.to) continue;
    const status = statusAsOf(c, period.to);
    if (status === undefined || !countsLive({ ...c, status }, held, late.today)) continue;
    const d = claimDue(c, claimRate(rates, gradeOn(person, c.date), c), floor, late);
    if (d !== NA) cents += toCents(d);
  }
  return cents;
}

/** A person's carried figure for a period: the due (as each claim shows it now) of their claims
 *  that belong to a period ending before this one starts (a claim's period is the one containing its
 *  due-by) and were still OPEN or PENDING at the end of this period's last day by their status log,
 *  counted as the period figures count them (skipping n/a, deferred claims and open claims dated
 *  within one of their holds), plus their opening balance for the period; 0.00 with nothing carried. Once the period is closed (or soft-closed),
 *  the figure fixed for them when it was closed. */
export function personPeriodCarried(period: Period, periods: Period[], person: Person, claims: Claim[], rates: Rate[], floor: string, late: Late): string {
  if (period.closed) return closedPersonCarried(period, person);
  const earlier = periods.filter((p) => p.to < period.from);
  const held = holdsOf([person]);
  let cents = 0;
  for (const c of claims) {
    if (c.personId !== person.id) continue;
    if (!earlier.some((p) => c.dueBy >= p.from && c.dueBy <= p.to)) continue;
    const status = statusAsOf(c, period.to);
    if (status !== 'OPEN' && status !== 'PENDING') continue;
    if (!countsLive({ ...c, status }, held, late.today)) continue;
    const d = claimDue(c, claimRate(rates, gradeOn(person, c.date), c), floor, late);
    if (d !== NA) cents += toCents(d);
  }
  cents += toCents(period.openings?.[String(person.id)] ?? '0.00');
  return formatCents(cents);
}

/** A person's due-total for a period: live while it is open; once closed, the figure fixed for
 *  them when it was closed (0.00 for a person added since). */
export function personPeriodDueTotal(period: Period, person: Person, claims: Claim[], rates: Rate[], floor: string, late: Late): string {
  if (period.closed) return closedPersonDueTotal(period, person);
  return formatCents(personLiveCents(period, person, claims, rates, floor, late));
}

/** A person's carried figure fixed for a closed period; 0.00 for a person added since it closed. */
export function closedPersonCarried(period: Period, person: Person): string {
  return period.closedPersonCarried?.[String(person.id)] ?? '0.00';
}

/** A person's due-total fixed for a closed period; 0.00 for a person added since it closed. */
export function closedPersonDueTotal(period: Period, person: Person): string {
  return period.closedPersonTotals?.[String(person.id)] ?? '0.00';
}

/** A period's due-total: the sum of the people's due-totals for it (an overdue claim's late charge on
 *  its figure, then the floor in force on its date applied last); 0.00 with nothing that counts. A closed
 *  period keeps the total fixed when closed (the sum of the people's fixed figures). */
export function periodDueTotal(period: Period, people: Person[], claims: Claim[], rates: Rate[], floor: string, late: Late): string {
  if (period.closed && period.closedTotal !== null) return period.closedTotal;
  let cents = 0;
  for (const p of people) cents += personLiveCents(period, p, claims, rates, floor, late);
  return formatCents(cents);
}

/** A period's classic due-total: the due (as each claim shows it now) of the claims whose due-by
 *  falls in it, each counted by the status it has now (OPEN, SETTLED and PENDING count), skipping
 *  n/a, deferred claims and open claims dated within one of their person's holds; 0.00 with nothing
 *  that counts. A closed period shows the total fixed when it was closed. */
export function classicPeriodDueTotal(period: Period, people: Person[], claims: Claim[], rates: Rate[], floor: string, late: Late): string {
  if (period.closed && period.closedTotal !== null) return period.closedTotal;
  const held = holdsOf(people);
  const byId = new Map(people.map((p) => [p.id, p]));
  let cents = 0;
  for (const c of claims) {
    const person = byId.get(c.personId);
    if (!person || c.dueBy < period.from || c.dueBy > period.to) continue;
    if (!countsLive(c, held, late.today)) continue;
    const d = claimDue(c, claimRate(rates, gradeOn(person, c.date), c), floor, late);
    if (d !== NA) cents += toCents(d);
  }
  return formatCents(cents);
}

/** How many claims belong to a period (a claim's period is the one containing its due-by), leaving
 *  out VOID and DELETED claims. */
export function periodClaimsCount(period: Period, claims: Claim[]): number {
  return claims.filter((c) => c.dueBy >= period.from && c.dueBy <= period.to && c.status !== 'VOID' && c.status !== 'DELETED').length;
}
