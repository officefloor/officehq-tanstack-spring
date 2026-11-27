import type { Claim } from '../claims/claims';
import { counts, heldIds, isOpen } from '../claims/claims';
import type { Person } from '../people/people';
import { gradeOn } from '../people/people';
import { claimDue, sumKnown } from '../rates/rates';
import type { Rate } from '../rates/rates';
import type { Late } from '../sheet/sheet';

/** The days from a date to another (yyyy-mm-dd each); negative when the first is after the second. */
export function daysBetween(from: string, to: string): number {
  const ms = (d: string) => {
    const [y, m, day] = d.split('-').map(Number);
    return Date.UTC(y, m - 1, day);
  };
  return Math.round((ms(to) - ms(from)) / 86_400_000);
}

/** A claim's age bucket on today: 0 to 30 days (a claim dated after today too), 31 to 60, 61 or more. */
export function ageBucket(date: string, today: string): 0 | 1 | 2 {
  const age = daysBetween(date, today);
  return age <= 30 ? 0 : age <= 60 ? 1 : 2;
}

/**
 * A person's due of their OPEN and PENDING claims that count, split by each claim's age on the
 * sheet's today: [0-30, 31-60, 61+], each added up skipping n/a.
 */
export function personAging(person: Person, claims: Claim[], rates: Rate[], floor: string, late: Late): [string, string, string] {
  const held = heldIds([person]);
  const buckets: string[][] = [[], [], []];
  for (const c of claims) {
    if (c.personId !== person.id || !isOpen(c.status) || !counts(c, held)) continue;
    buckets[ageBucket(c.date, late.today)].push(claimDue(c, gradeOn(person, c.date), rates, floor, late));
  }
  return [sumKnown(buckets[0]), sumKnown(buckets[1]), sumKnown(buckets[2])];
}
