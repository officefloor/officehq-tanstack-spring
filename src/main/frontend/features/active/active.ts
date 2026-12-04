import { countsLive, holdsOf, isOpen } from '../claims/claimsQuery';
import type { Claim } from '../claims/claimsQuery';
import { addDays } from '../claims/overdue';
import type { Person } from '../people/peopleQuery';

/** How many days, up to and including the sheet's today, a claim keeps its person active. */
export const ACTIVE_DAYS = 30;

/** Whether a person is active: they have an open (OPEN or PENDING) claim that counts (live, so not
 *  deferred nor held) dated within the {@link ACTIVE_DAYS} days up to and including the sheet's today. */
export function isActive(person: Person, claims: Claim[], today: string): boolean {
  const held = holdsOf([person]);
  const from = addDays(today, -(ACTIVE_DAYS - 1));
  return claims.some(
    (c) => c.personId === person.id && isOpen(c) && countsLive(c, held, today) && c.date >= from && c.date <= today,
  );
}
