import { counts, isOpen, type Claim } from '../claims/claims';
import { heldOf, type Person } from '../people/people';
import { addDays } from '../overdue/overdue';

/** How many days, up to and including the sheet's today, a claim keeps its person active. */
export const ACTIVE_DAYS = 30;

/** Whether a person is active: they have an OPEN or PENDING claim that counts, dated within the 30 days up to and
 *  including the sheet's today. */
export function isActive(person: Person, claims: Claim[], today: string | undefined): boolean {
  if (today === undefined) return false;
  const since = addDays(today, -(ACTIVE_DAYS - 1));
  const held = heldOf(person);
  return claims.some(
    (c) => c.personId === person.id && isOpen(c) && counts(c, held) && since <= c.date && c.date <= today,
  );
}
